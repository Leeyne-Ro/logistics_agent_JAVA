package com.leeyne.logistics.config;

import com.leeyne.logistics.security.CurrentAccountFilter;
import com.leeyne.logistics.security.RestAccessDeniedHandler;
import com.leeyne.logistics.security.RestAuthenticationEntryPoint;
import com.leeyne.logistics.security.SessionAccountValidator;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

import java.util.List;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityContextRepository securityContextRepository() {      // 注册存储组件
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public CsrfTokenRepository csrfTokenRepository() {      // CSRF保护
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    public SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository  csrfTokenRepository) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(),
                new CsrfAuthenticationStrategy(csrfTokenRepository)
        ));
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AuthenticationManager authenticationManager,
            SecurityContextRepository contextRepository,
            CsrfTokenRepository csrfTokenRepository,
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RestAccessDeniedHandler accessDeniedHandler,
            SessionAccountValidator sessionAccountValidator,
            @Value("${app.security.public-api-docs:false}") boolean publicApiDocs
    ) throws Exception {
        http.authenticationManager(authenticationManager);
        http.securityContext(context -> context
                .securityContextRepository(contextRepository)
                .requireExplicitSave(true)
        );

        http.addFilterAfter(new CurrentAccountFilter(sessionAccountValidator, authenticationEntryPoint), SecurityContextHolderFilter.class);

        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED));

        http.csrf(csrf -> csrf.csrfTokenRepository(csrfTokenRepository));

        // 只有获取CSRF Token和提交登录允许匿名访问
        http.authorizeHttpRequests(authorize -> {
            authorize.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                    .requestMatchers(HttpMethod.GET, "/auth/csrf").permitAll()
                    .requestMatchers(HttpMethod.POST, "/auth/login").permitAll();

            if (publicApiDocs) {        // 开发环境的文档开关
                authorize.requestMatchers(
                        HttpMethod.GET,
                        "/swagger-ui.html",
                        "/swagger-ui/**",
                        "/v3/api-docs",
                        "/v3/api-docs/**",
                        "/v3/api-docs.yaml"
                ).permitAll();
            }
            authorize.requestMatchers(
                    HttpMethod.GET,
                    "/swagger-ui.html",
                    "/swagger-ui/**",
                    "/v3/api-docs",
                    "/v3/api-docs/**",
                    "/v3/api-docs.yaml"
            ).authenticated();

            authorize.requestMatchers("/warehouses", "/warehouses/**", "/db-check").hasAuthority("system_admin");       // 限制仓库管理和数据库检查
            authorize.requestMatchers("/users", "/users/**","/vehicles", "/vehicles/**", "/stores", "/stores/**")
                    .hasAnyAuthority("system_admin", "warehouse_admin");       // 其他三个基础管理模块允许两种管理员

            authorize.requestMatchers("/auth/me", "/auth/password").authenticated();    // 允许已登录用户访问本人身份相关入口

            authorize.requestMatchers(HttpMethod.POST, "/planning-jobs/{jobId}/adopt", "/tasks", "/tasks/import/preview", "/tasks/import/confirm", "/planning-jobs").hasAnyAuthority("system_admin", "warehouse_admin", "dispatcher");
            authorize.requestMatchers(HttpMethod.PUT, "/tasks/{id}").hasAnyAuthority("system_admin", "warehouse_admin", "dispatcher");
            authorize.requestMatchers(HttpMethod.GET, "/dispatch-batches/{batchId}/map-data", "/dispatch-batches/{batchId}", "/dispatch-batches", "/planning-jobs/{jobId}/map-data", "/planning-jobs/{jobId}/result","/planning-jobs", "/tasks", "/tasks/store-options", "/tasks/{id}", "/tasks/import/template").hasAnyAuthority("system_admin", "warehouse_admin", "dispatcher");
            authorize.requestMatchers(HttpMethod.PATCH, "/tasks/{id}/ready", "/tasks/{id}/cancel").hasAnyAuthority("system_admin", "warehouse_admin", "dispatcher");
            authorize.requestMatchers(HttpMethod.DELETE, "/tasks/{id}", "/planning-jobs/{jobId}").hasAnyAuthority("system_admin", "warehouse_admin", "dispatcher");


            authorize.anyRequest().denyAll();
        });


        http.exceptionHandling(exceptions -> exceptions     // 接上JSON错误处理
                .authenticationEntryPoint(authenticationEntryPoint)
                .accessDeniedHandler(accessDeniedHandler)
        );

        // 关闭默认表单登录、HTTP Basic和请求缓存
        http.formLogin(form -> form.disable());
        http.httpBasic(basic -> basic.disable());
        http.requestCache(cache -> cache.disable());

        http.logout(logout -> logout        // 清理认证和 Session，返回 204
                .logoutUrl("/auth/logout")
                .invalidateHttpSession(true)
                .clearAuthentication(true)
                .deleteCookies("JSESSIONID")
                .logoutSuccessHandler((request, response, authentication) ->
                        response.setStatus(204))
        );

        return http.build();
    }
}
