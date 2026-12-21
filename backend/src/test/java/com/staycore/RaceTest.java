package com.staycore;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.time.*;
import java.net.*;
import java.net.http.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.testcontainers.containers.*;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties="management.server.port=0")
class RaceTest {
    @Container static final PostgreSQLContainer<?> pg=new PostgreSQLContainer<>("postgres:16-alpine");
    @Container static final GenericContainer<?> redis=new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    @Container static final GenericContainer<?> mq=new GenericContainer<>("rabbitmq:3.13-alpine")
        .withEnv("RABBITMQ_DEFAULT_USER","hotel").withEnv("RABBITMQ_DEFAULT_PASS","test").withExposedPorts(5672);
    @DynamicPropertySource static void configure(DynamicPropertyRegistry r){
        r.add("spring.datasource.url",pg::getJdbcUrl);
        r.add("spring.datasource.username",pg::getUsername);
        r.add("spring.datasource.password",pg::getPassword);
        r.add("spring.data.redis.host",redis::getHost);
        r.add("spring.data.redis.port",redis::getFirstMappedPort);
        r.add("spring.rabbitmq.host",mq::getHost);
        r.add("spring.rabbitmq.port",mq::getFirstMappedPort);
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    final HttpClient client=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    String token;
    LocalDate day=LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(5);
    HttpResponse<String> post(String path,Object body,String key) throws Exception {
        var req=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/"+path))
            .timeout(Duration.ofSeconds(60)).header("Content-Type","application/json").header("Idempotency-Key",key);
        if(token!=null)req.header("Authorization","Bearer "+token);
        return client.send(req.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());
    }
    @BeforeEach void login() throws Exception{
        var r=post("auth/login",Map.of("email","guest@stay.test","password","DemoHotel!2027"),"login");
        assertEquals(200,r.statusCode(),r.body());token=json.readTree(r.body()).get("accessToken").asText();
    }
    UUID room(String number){return db.queryForObject("select id from rooms where room_number=?",UUID.class,number);}
    Map<String,Object> request(UUID id,LocalDate start){
        return Map.of("roomId",id,"checkIn",start.toString(),"checkOut",start.plusDays(2).toString(),"guests",2);
    }
    @Autowired com.staycore.room.Inventory inventory;
    @Autowired org.springframework.data.redis.core.StringRedisTemplate redisClient;

    private int available(UUID id,LocalDate start,LocalDate end){
        var query=new com.staycore.room.Inventory.Search(start,end,2,null,null,null,null,0,20,null);
        return json.valueToTree(inventory.search(query,id)).size();
    }

    @Test void cacheTracksOverlappingNightsAndRestoresCancelledInventory() throws Exception {
        UUID id=room("108");
        LocalDate date=day.plusDays(12);
        String adjacent="availability:night:"+date.plusDays(2);
        // Warm versions and the cached overlapping search before the write.
        for(int i=0;i<6;i++)assertEquals(1,available(id,date.plusDays(1),date.plusDays(3)));
        String before=redisClient.opsForValue().get(adjacent);
        assertNotNull(before);
        var created=post("bookings",request(id,date),"cache-book");
        assertEquals(201,created.statusCode(),created.body());
        assertEquals(before,redisClient.opsForValue().get(adjacent));
        assertEquals(0,available(id,date.plusDays(1),date.plusDays(3)));
        assertEquals(1,available(id,date.plusDays(2),date.plusDays(3)));
        String booking=json.readTree(created.body()).get("id").asText();
        assertEquals(200,post("bookings/"+booking+"/cancel",Map.of(),"cache-cancel").statusCode());
        assertEquals(1,available(id,date.plusDays(1),date.plusDays(3)));
    }

    @Test void concurrentWriters() throws Exception{
        UUID id=room("101");
        var body=request(id,day);
        var barrier=new CyclicBarrier(50);
        var calls=new ArrayList<Future<HttpResponse<String>>>();
        try(var pool=Executors.newFixedThreadPool(50)){
            for(int i=0;i<50;i++)calls.add(pool.submit(()->{
                barrier.await(15,TimeUnit.SECONDS);
                return post("bookings",body,UUID.randomUUID().toString());
            }));
            int won=0,lost=0;
            for(var f:calls){
                var r=f.get(70,TimeUnit.SECONDS);
                if(r.statusCode()==201)won++;
                else if(r.statusCode()==409&&r.body().contains("ROOM_UNAVAILABLE"))lost++;
                else fail(r.statusCode()+" "+r.body());
            }
            assertEquals(1,won);assertEquals(49,lost);
            assertEquals(1,db.queryForObject("select count(*) from room_allocations where room_id=? and active",Integer.class,id));
            assertEquals(1,db.queryForObject("select count(*) from stays where room_id=?",Integer.class,id));
        }
    }
    @Test void replayAndAdjacency() throws Exception {
        UUID id=room("102");
        var a=post("bookings",request(id,day),"first");
        assertEquals(201,a.statusCode(),a.body());
        var b=post("bookings",request(id,day),"first");
        assertEquals(json.readTree(a.body()),json.readTree(b.body()));
        assertEquals(409,post("bookings",request(id,day.plusDays(2)),"first").statusCode());
        assertEquals(409,post("bookings",request(id,day.plusDays(1)),"overlap").statusCode());
        assertEquals(201,post("bookings",request(id,day.plusDays(2)),"adjacent").statusCode());
    }
    @Test void lateCaptureCannotReviveHold() throws Exception {
        UUID room=room("103");
        var b=json.readTree(post("bookings",request(room,day),"late").body()).get("id").asText();
        var p=json.readTree(post("bookings/"+b+"/payments",Map.of(),"capture").body()).get("id").asText();
        db.update("update room_allocations set hold_expires_at=now()-interval '1 minute' where room_id=?",room);
        for(int i=0;i<2;i++)assertEquals(200,post("mock-payments/"+p+"/simulate",Map.of(),"simulation").statusCode());
        assertEquals("CANCELLED",db.queryForObject("select status from bookings where id=?::uuid",String.class,b));
        assertEquals(1,db.queryForObject("select count(*) from refunds where payment_id=?::uuid",Integer.class,p));
        assertEquals(201,post("bookings",request(room,day),"replacement").statusCode());
    }
    @Test void successfulCaptureAndCancellation() throws Exception {
        var b=json.readTree(post("bookings",request(room("104"),day),"ok").body()).get("id").asText();
        var p=json.readTree(post("bookings/"+b+"/payments",Map.of(),"attempt").body()).get("id").asText();
        assertEquals(200,post("mock-payments/"+p+"/simulate",Map.of(),"simulation").statusCode());
        assertEquals("CONFIRMED",db.queryForObject("select status from bookings where id=?::uuid",String.class,b));
        assertEquals(200,post("bookings/"+b+"/cancel",Map.of(),"cancel").statusCode());
        assertEquals(1,db.queryForObject("select count(*) from refunds where payment_id=?::uuid",Integer.class,p));
    }

    @Test void concurrentReplayHasOneLogicalResult() throws Exception {
        var id=room("105");
        var payload=request(id,day);
        try(var pool=Executors.newFixedThreadPool(12)){
            var barrier=new CyclicBarrier(12);
            Set<String> ids=new HashSet<>();
            List<Future<String>> jobs=new ArrayList<>();
            for(int i=0;i<12;i++)jobs.add(pool.submit(()->{
                barrier.await(15,TimeUnit.SECONDS);
                var result=post("bookings",payload,"shared-intent");
                assertEquals(201,result.statusCode(),result.body());
                return json.readTree(result.body()).get("id").asText();
            }));
            for(var job:jobs)ids.add(job.get(70,TimeUnit.SECONDS));
            assertEquals(1,ids.size());
            assertEquals(1,db.queryForObject("select count(*) from stays where room_id=?",Integer.class,id));
        }
    }
    @Test void maintenanceAndDirectDatabaseWrite() throws Exception {
        var id=room("106");
        String sql="insert into room_allocations(room_id,start_date,end_date,allocation_type) values(?,?,?,?)";
        db.update(sql,id,day,day.plusDays(2),"MAINTENANCE");
        assertEquals(409,post("bookings",request(id,day),"maintenance").statusCode());
        var conflict=assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
            ()->db.update(sql,id,day.plusDays(1),day.plusDays(3),"BOOKING"));
        assertEquals("23P01",((java.sql.SQLException)conflict.getMostSpecificCause()).getSQLState());
        assertEquals(201,post("bookings",request(room("107"),day),"different").statusCode());
    }
}
