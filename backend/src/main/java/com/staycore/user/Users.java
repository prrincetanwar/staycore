package com.staycore.user;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.staycore.auth.AuthService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@Service
@Transactional
public class Users {
    public record Signup(@NotBlank @Size(max=120) String fullName,@Email @NotBlank String email,
        @NotNull @Size(min=10,max=72) String password){}
    public record Profile(@NotBlank @Size(max=120) String fullName,@Size(max=20) String phone){}
    private final Db db;
    private final BCryptPasswordEncoder passwords;
    private final AuthService auth;
    public Users(Db db,BCryptPasswordEncoder passwords,AuthService auth){this.db=db;this.passwords=passwords;this.auth=auth;}
    static final String SELECT="select id,email,full_name,phone,role,enabled from users ";
    public Object get(UUID id){ return db.one(SELECT+"where id=?",id); }
    public Object create(Signup s,String role) {
        UUID id=db.id("insert into users(full_name,email,password_hash,role) values(?,lower(?),?,?) returning id",
            s.fullName(),s.email(),passwords.encode(s.password()),role);
        db.audit("CREATE","USER",id);
        return get(id);
    }
    public Object update(Profile p){
        db.update("update users set full_name=?,phone=? where id=?",p.fullName(),p.phone(),actor());
        return get(actor());
    }
    public Object list(String email,boolean guests,int page) {
        return db.list(SELECT+"where (not ? or role='GUEST') and email like lower(?) order by email limit 30 offset ?",
            guests,email+"%",offset(page,30));
    }
    public Object manage(UUID id,String role,Boolean enabled) {
        require(!id.equals(actor()),"SELF_CHANGE");
        db.update("update users set role=coalesce(?,role),enabled=coalesce(?,enabled) where id=?",role,enabled,id);
        auth.revoke(id);
        db.audit("ACCESS_CHANGED","USER",id);
        return get(id);
    }
}
