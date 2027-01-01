package in.ledgerguard;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.*;
import jakarta.validation.*;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.flyway.FlywayConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.cors.*;

@SpringBootApplication
@RestController
@RequestMapping("/api/v1")
public class Application {
    public static void main(String[] args) { SpringApplication.run(Application.class,args); }
    final JdbcTemplate db;
    final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
    final SecretKeySpec key;
    final boolean demo;
    final Risk risk;
    final Limiter limiter;

    Application(JdbcTemplate db, Environment env, @Value("${demo}") boolean demo, Risk risk, Limiter limiter) {
        this.db=db; this.demo=demo; this.risk=risk; this.limiter=limiter;
        byte[] secret=env.getProperty("JWT_SECRET","").getBytes(StandardCharsets.UTF_8);
        if(secret.length==0 && env.matchesProfiles("dev & !prod"))
            secret=new SecureRandom().generateSeed(32);
        if(secret.length<32 || env.getProperty("JWT_SECRET","").matches("\\s{32,}")) throw new IllegalStateException("JWT_SECRET requires at least 32 random bytes");
        key=new SecretKeySpec(secret,"HmacSHA256");
    }

    @Bean static FlywayConfigurationCustomizer migrations(@Value("${demo}") boolean demo) {
        return config -> { if(demo) config.locations("classpath:db/migration","classpath:db/demo"); };
    }

    @Bean SecurityFilterChain security(HttpSecurity http, @Value("${origins}") List<String> origins,
                                       ObjectMapper mapper) throws Exception {
        var cors=new CorsConfiguration();
        if(origins.stream().anyMatch(s->s.contains("*"))) throw new IllegalArgumentException("Explicit origins required");
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET","POST","OPTIONS"));
        cors.setAllowedHeaders(List.of("Content-Type","Authorization","Idempotency-Key"));
        cors.setExposedHeaders(List.of("X-Idempotent-Replay"));
        var converter=new JwtAuthenticationConverter();
        var roles=new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("role"); roles.setAuthorityPrefix("ROLE_");
        converter.setJwtGrantedAuthoritiesConverter(roles);
        org.springframework.security.web.AuthenticationEntryPoint unauthorized=(req,res,e)->error(mapper,req,res,401);
        return http.csrf(c->c.disable()).cors(c->c.configurationSource(req->cors))
            .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a->a.requestMatchers("/api/v1/auth/login","/api/v1/auth/register","/api/v1/health",
                "/actuator/health","/swagger-ui.html","/swagger-ui/**","/v3/api-docs/**","/error").permitAll()
                .requestMatchers("/api/v1/fraud/**","/api/v1/audit/logs","/api/v1/audit/simulate-tamper","/api/v1/audit/reset").hasRole("ADMIN")
                .anyRequest().authenticated())
            .oauth2ResourceServer(s->s.jwt(j->j.decoder(NimbusJwtDecoder.withSecretKey(key).build())
                .jwtAuthenticationConverter(converter)).authenticationEntryPoint(unauthorized))
            .exceptionHandling(e->e.authenticationEntryPoint(unauthorized).accessDeniedHandler((req,res,x)->error(mapper,req,res,403)))
            .build();
    }

    static void error(ObjectMapper json,HttpServletRequest req,HttpServletResponse res,int code) throws java.io.IOException {
        res.setStatus(code); res.setContentType("application/problem+json");
        json.writeValue(res.getOutputStream(),Errors.body(code,code==401?"Sign in again":"Admin access required",req,Map.of()));
    }

    @GetMapping("/health") Map<String,Object> health() {
        return Map.of("status","ok","demo",demo,"modelLoaded",risk.live());
    }
    record Credentials(@Email @NotBlank @Size(max=254) String email,
                       @Size(min=10,max=64) @NotBlank String password,
                       @Pattern(regexp="[\\p{L} .'-]{2,80}") String name) {}

    @PostMapping({"/auth/register","/auth/login"})
    Map<String,Object> login(@Valid @RequestBody Credentials c,HttpServletRequest req) {
        String email=c.email.strip().toLowerCase(Locale.ROOT);
        limiter.check("ip"+req.getRemoteAddr(),60);
        limiter.check("login"+email,20);
        if(c.password.getBytes(StandardCharsets.UTF_8).length>72) throw new Fault(400,"Password exceeds 72 bytes");
        if(req.getRequestURI().endsWith("register")){
            if(c.name==null || c.name.strip().length()<2) throw new Fault(400,"Enter your full name");
            db.update("insert into users(id,full_name,email,password_hash,role) values(?,?,?,?, 'USER')",
                UUID.randomUUID(),c.name.strip(),email,passwords.encode(c.password));
        }
        var rows=db.queryForList("select * from users where email=?",email);
        if(rows.isEmpty() || !passwords.matches(c.password,(String)rows.get(0).get("password_hash")))
            throw new Fault(401,"Check your email and password");
        var user=rows.get(0);
        var now=Instant.now();
        var claims=JwtClaimsSet.builder().subject(user.get("id").toString()).issuedAt(now).expiresAt(now.plusSeconds(900))
            .claim("role",user.get("role")).claim("name",user.get("full_name")).claim("email",email).build();
        var encoder=new NimbusJwtEncoder(new com.nimbusds.jose.jwk.source.ImmutableSecret<>(key));
        return Map.of("token",encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims)).getTokenValue());
    }
    @GetMapping("/auth/me") Map<String,Object> me(@AuthenticationPrincipal Jwt jwt){ return jwt.getClaims(); }
}

@org.springframework.stereotype.Component
class Limiter {
    private final Map<String,Integer> counts=new ConcurrentHashMap<>();
    private long minute;
    synchronized void check(String key,int max){
        long now=System.currentTimeMillis()/60000;
        if(minute!=now){counts.clear(); minute=now;}
        if(counts.merge(key,1,Integer::sum)>max) throw new Fault(429,"Too many requests. Retry in a minute.");
    }
}

class Fault extends RuntimeException {
    final int code;
    Fault(int code,String message){super(message);this.code=code;}
}

@RestControllerAdvice
class Errors {
    static Map<String,Object> body(int code,String message,HttpServletRequest req,Map<String,String> fields){
        return Map.of("timestamp",Instant.now(),"status",code,"message",message,"path",req.getRequestURI(),
            "fieldErrors",fields,"error",HttpStatus.valueOf(code).getReasonPhrase());
    }
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> handle(Exception e,HttpServletRequest req){
        var fields=new TreeMap<String,String>();
        if(e instanceof MethodArgumentNotValidException v)
            v.getFieldErrors().forEach(f->fields.put(f.getField(),f.getDefaultMessage()));
        Fault f;
        if(e instanceof Fault problem) f=problem;
        else if(e instanceof DataIntegrityViolationException) f=new Fault(409,"Duplicate or conflicting record");
        else if(e instanceof org.springframework.web.ErrorResponse web) f=new Fault(web.getStatusCode().value(),"Invalid request");
        else if(e instanceof org.springframework.http.converter.HttpMessageNotReadableException ||
            e instanceof org.springframework.beans.TypeMismatchException) f=new Fault(400,"Check the request format");
        else {org.slf4j.LoggerFactory.getLogger(Errors.class).error("Request failed: {}",e.getClass().getName());
            f=new Fault(500,"Request could not be completed");}
        return ResponseEntity.status(f.code).contentType(MediaType.APPLICATION_PROBLEM_JSON)
            .body(body(f.code,f.getMessage(),req,fields));
    }
}
