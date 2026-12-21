package com.staycore.billing;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import java.math.BigDecimal;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.*;
import com.staycore.booking.StayState;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;

@Service
@Transactional
public class Billing {
    private final Db db;
    private final StayState state;
    private final Once once;
    public Billing(Db db,StayState state,Once once){this.db=db;this.state=state;this.once=once;}
    public record Charge(@NotBlank String category,@NotBlank @Size(max=60) String description,@Positive int quantity,
        @NotNull @Positive BigDecimal unitPrice,@NotNull @PositiveOrZero @Max(100) BigDecimal taxRate){}
    public Object bill(UUID id){
        var b=db.one("select * from bills where id=?",id);
        own(b.get("guest_id"));b.put("items",charges(id));return b;
    }
    public Object charges(UUID id){
        own(state.read(id).get("guest_id"));return db.list("select * from extra_charges where booking_id=?",id);
    }
    public Object change(UUID booking,UUID item,Charge c,String key){
        UUID id=item==null?booking:db.id("select booking_id from extra_charges where id=?",item);
        return once.run("charge:"+id+":"+item,key,c,()->{
            require("CHECKED_IN".equals(state.lock(id).get("status")),"NOT_CHECKED_IN");
            require(db.list("select id from payments where booking_id=? and purpose='EXTRA' and status<>'FAILED'",id).isEmpty(),"BILL_LOCKED");
            if(item==null)db.update("""
                insert into extra_charges(booking_id,category,description,quantity,unit_price,tax_rate,created_by)
                values(?,?,?,?,?,?,?)
                """,id,c.category,c.description,c.quantity,c.unitPrice,c.taxRate,actor());
            else if(c==null)db.update("delete from extra_charges where id=?",item);
            else db.update("update extra_charges set category=?,description=?,quantity=?,unit_price=?,tax_rate=? where id=?",
                c.category,c.description,c.quantity,c.unitPrice,c.taxRate,item);
            db.audit("CHANGE_CHARGES","BOOKING",id);
            return bill(id);
        });
    }
    public Object request(UUID id){
        require("CHECKED_OUT".equals(state.read(id).get("status")),"NOT_CHECKED_OUT");
        db.emit("INVOICE",id);return Map.of("bookingId",id);
    }
    private static final String INFO="select id,booking_id,invoice_number,issued_at,total_amount from invoices ";
    public Object list(UUID id){
        own(state.read(id).get("guest_id"));return db.list(INFO+"where booking_id=?",id);
    }
    public Map<String,Object> invoice(UUID id){
        var inv=db.one(INFO+"where id=?",id);
        own(state.read((UUID)inv.get("booking_id")).get("guest_id"));
        inv.put("items",db.list("select * from invoice_items where invoice_id=? order by id",id));
        return inv;
    }
    public ResponseEntity<byte[]> pdf(UUID id){
        invoice(id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
            .header("Content-Disposition","attachment; filename=invoice-"+id+".pdf")
            .body((byte[])db.one("select pdf from invoices where id=?",id).get("pdf"));
    }
    public void email(UUID id){
        var inv=invoice(id);
        UUID guest=db.id("select guest_id from bookings where id=?",inv.get("booking_id"));
        db.mail(guest,"StayCore invoice "+inv.get("invoice_number"),"Your final invoice is attached.",id);
    }
    public void generate(UUID booking){
        var s=state.lock(booking);
        require("CHECKED_OUT".equals(s.get("status")),"NOT_CHECKED_OUT");
        if(!db.list("select id from invoices where booking_id=?",booking).isEmpty())return;
        var inv=db.one("insert into invoices(booking_id,total_amount) select id,total_amount+extras from bills where id=? returning id,invoice_number,total_amount",booking);
        UUID id=(UUID)inv.get("id");
        db.update("""
            insert into invoice_items(invoice_id,description,quantity,unit_price,tax_amount,total)
            select ?,'Stay after discount',1,subtotal-discount_amount,tax_amount,total_amount from bookings where id=?
            """,id,booking);
        db.update("""
            insert into invoice_items(invoice_id,description,quantity,unit_price,tax_amount,total)
            select ?,description,quantity,unit_price,amount-quantity*unit_price,amount from extra_charges where booking_id=?
            """,id,booking);
        List<String> lines=new ArrayList<>();
        lines.add("STAYCORE    /    INVOICE "+inv.get("invoice_number")+"    /    INR");
        lines.add("Booking "+s.get("booking_reference")+"     "+s.get("start_date")+" to "+s.get("end_date"));
        lines.add("Room subtotal "+s.get("subtotal")+"    Discount "+s.get("discount_amount"));
        for(var item:db.list("select * from invoice_items where invoice_id=? order by id",id)){
            lines.add(item.get("description").toString());
            lines.add("    "+item.get("quantity")+" x "+item.get("unit_price")+"    Tax "+item.get("tax_amount")+"    Total "+item.get("total"));
        }
        lines.add("TOTAL PAID    INR "+inv.get("total_amount"));
        db.update("update invoices set pdf=? where id=?",render(lines),id);
        db.mail((UUID)s.get("guest_id"),"StayCore invoice","Thank you for staying with us.",id);
    }
    private byte[] render(List<String> lines){
        try(var doc=new PDDocument();var bytes=new java.io.ByteArrayOutputStream()){
            var font=new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for(int i=0;i<lines.size();i+=35){
                var page=new PDPage();doc.addPage(page);
                try(var pen=new PDPageContentStream(doc,page)){
                    pen.beginText();pen.setFont(font,11);pen.newLineAtOffset(46,730);
                    for(String line:lines.subList(i,Math.min(i+35,lines.size()))){
                        pen.showText(line.replaceAll("[^ -~]","?"));pen.newLineAtOffset(0,-19);
                    }
                    pen.endText();
                }
            }
            doc.save(bytes);return bytes.toByteArray();
        }catch(java.io.IOException ex){throw new IllegalStateException(ex);}
    }
}
