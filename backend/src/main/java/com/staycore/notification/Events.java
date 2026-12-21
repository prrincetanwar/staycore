package com.staycore.notification;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.staycore.billing.Billing;
import com.staycore.payment.Payments;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.context.annotation.Bean;
import org.springframework.mail.javamail.*;
import org.springframework.scheduling.annotation.Scheduled;

@Service
public class Events {
    private final Db db;
    private final RabbitTemplate rabbit;
    private final Billing billing;
    private final Payments payments;
    private final JavaMailSender smtp;
    @org.springframework.beans.factory.annotation.Value("${MAIL_FROM:desk@stay.test}") String from;
    public Events(Db db,RabbitTemplate rabbit,Billing billing,Payments payments,JavaMailSender smtp){
        this.db=db;this.rabbit=rabbit;this.billing=billing;this.payments=payments;this.smtp=smtp;
    }
    @Bean static Queue jobs(){
        return QueueBuilder.durable("stay.jobs").deadLetterExchange("").deadLetterRoutingKey("stay.dead").build();
    }
    @Bean static Queue dead(){return QueueBuilder.durable("stay.dead").build();}

    @Scheduled(fixedDelay=1000)
    public void publish(){
        // Lease a batch atomically. A crashed publisher leaves it eligible for redelivery.
        var batch=db.list("""
            update outbox_events set due=clock_timestamp()+interval '2 minutes',attempts=attempts+1
            where id in (select id from outbox_events where sent_at is null and due<=now()
            order by due limit 20 for update skip locked) returning id,correlation_id
            """);
        for(var row:batch){
            String id=row.get("id").toString();
            var confirm=new CorrelationData(UUID.randomUUID().toString());
            try{
                rabbit.convertAndSend("","stay.jobs",id,m->{
                    m.getMessageProperties().setCorrelationId(Objects.toString(row.get("correlation_id"),id));
                    return m;
                },confirm);
                if(confirm.getFuture().get(3,java.util.concurrent.TimeUnit.SECONDS).isAck()&&confirm.getReturned()==null)
                    db.update("update outbox_events set sent_at=now() where id=?",row.get("id"));
            }catch(Exception ex){
                org.slf4j.LoggerFactory.getLogger(Events.class).warn("Publication pending {}",id);
                if(ex instanceof InterruptedException){Thread.currentThread().interrupt();return;}
            }
        }
    }
    @Transactional
    @RabbitListener(queues="stay.jobs")
    public void consume(org.springframework.amqp.core.Message message) throws Exception {
        UUID id=UUID.fromString(new String(message.getBody(),java.nio.charset.StandardCharsets.UTF_8));
        try(var scope=org.slf4j.MDC.putCloseable("correlationId",Objects.toString(message.getMessageProperties().getCorrelationId(),id.toString()))){
            if(db.update("insert into processed_events(id) values(?) on conflict do nothing",id)==0)return;
            var event=db.one("select kind,resource_id from outbox_events where id=?",id);
            UUID target=(UUID)event.get("resource_id");
            switch((String)event.get("kind")){
                case "INVOICE" -> billing.generate(target);
                case "REFUND" -> payments.completeRefund(target);
                case "MAIL" -> send(target);
                case "REMINDER" -> {
                    for(var s:db.list("select guest_id,start_date from stays where id=? and status='CONFIRMED'",target))
                        db.mail((UUID)s.get("guest_id"),"Your upcoming stay","Check-in from 14:00 on "+s.get("start_date"),null);
                }
                default -> throw new IllegalArgumentException("Unknown event");
            }
        }
    }
    private void send(UUID id) throws Exception {
        var row=db.one("select n.*,u.email from notifications n join users u on u.id=n.user_id where n.id=? for update of n",id);
        if(row.get("sent_at")!=null)return;
        var message=smtp.createMimeMessage();
        var helper=new MimeMessageHelper(message,true,"UTF-8");
        helper.setFrom(from);helper.setTo((String)row.get("email"));
        helper.setSubject((String)row.get("subject"));helper.setText((String)row.get("body"));
        if(row.get("attachment")!=null){
            var pdf=(byte[])db.one("select pdf from invoices where id=?",row.get("attachment")).get("pdf");
            helper.addAttachment("invoice.pdf",new org.springframework.core.io.ByteArrayResource(pdf));
        }
        smtp.send(message);
        db.update("update notifications set sent_at=now(),body=case when subject='Password reset' then '[sent]' else body end where id=?",id);
    }
}
