package org.dromara.traffic;

import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.domain.model.LoginUser;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.system.domain.vo.SysClientVo;
import org.dromara.system.domain.vo.SysUserVo;
import org.dromara.system.service.ISysClientService;
import org.dromara.system.service.ISysUserService;
import org.dromara.web.domain.vo.LoginVo;
import org.dromara.web.service.SysLoginService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableConfigurationProperties(TrafficOidc.Settings.class)
@ConditionalOnProperty(name = "traffic.sso.enabled", havingValue = "true")
public class TrafficOidc {
    @ConfigurationProperties("traffic.sso")
    public record Settings(String issuer, String backchannel, String callback, String frontend,
                           String clientId, String clientSecret, String ruoyiClientId) {
    }

    @Bean
    ClientRegistrationRepository trafficRegistrations(Settings settings) {
        String browserEndpoint = settings.issuer() + "/protocol/openid-connect";
        String serviceEndpoint = settings.backchannel() + "/protocol/openid-connect";
        ClientRegistration registration = ClientRegistration.withRegistrationId("traffic")
            .clientId(settings.clientId()).clientSecret(settings.clientSecret())
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri(settings.callback())
            .scope("openid")
            .issuerUri(settings.issuer())
            .authorizationUri(browserEndpoint + "/auth")
            .tokenUri(serviceEndpoint + "/token")
            .jwkSetUri(serviceEndpoint + "/certs")
            .clientName("统一身份认证").build();
        return new InMemoryClientRegistrationRepository(registration);
    }

    @Bean
    SecurityFilterChain trafficOidcChain(HttpSecurity http, Settings settings) throws Exception {
        return http
            .securityMatcher("/traffic/oauth/**", "/traffic/oidc/callback", "/traffic/exchange")
            .authorizeHttpRequests(requests -> requests.requestMatchers("/traffic/exchange").authenticated()
                .anyRequest().permitAll())
            .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .csrf(csrf -> csrf.ignoringRequestMatchers("/traffic/exchange"))
            .requestCache(cache -> cache.disable())
            .oauth2Login(login -> login
                .authorizationEndpoint(endpoint -> endpoint.baseUri("/traffic/oauth"))
                .redirectionEndpoint(endpoint -> endpoint.baseUri("/traffic/oidc/callback"))
                .authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
                .successHandler((request, response, authentication) -> response.sendRedirect(settings.frontend() + "login?continue=1"))
                .failureHandler((request, response, exception) -> {
                    org.slf4j.LoggerFactory.getLogger(TrafficOidc.class).warn("OIDC login failed: {}", exception.getMessage());
                    response.sendRedirect(settings.frontend() + "login?error=oidc");
                }))
            .build();
    }

    @RestController
    @RequiredArgsConstructor
    @ConditionalOnProperty(name = "traffic.sso.enabled", havingValue = "true")
    static class Exchange {
        private final JdbcTemplate database;
        private final Settings settings;
        private final ISysUserService users;
        private final ISysClientService clients;
        private final SysLoginService login;

        @PostMapping("/traffic/exchange")
        R<LoginVo> exchange(@AuthenticationPrincipal OidcUser identity, HttpServletRequest request,
                            @RequestHeader(value = "X-Traffic-Login", required = false) String intent) {
            if (!"1".equals(intent) || identity == null || request.getSession(false) == null) {
                return R.fail(401, "登录会话已失效");
            }
            request.getSession(false).invalidate();
            List<Long> mappings = database.queryForList(
                "SELECT user_id FROM traffic_oidc_account WHERE issuer = ? AND subject = ?",
                Long.class, identity.getIssuer().toString(), identity.getSubject());
            if (mappings.isEmpty()) {
                return R.fail(403, "统一账号尚未绑定到本系统");
            }
            SysUserVo user = users.selectUserById(mappings.get(0));
            SysClientVo client = clients.queryByClientId(settings.ruoyiClientId());
            if (user == null || !"0".equals(user.getStatus()) || client == null || !"0".equals(client.getStatus())) {
                return R.fail(403, "本系统用户或客户端不可用");
            }
            LoginUser principal = login.buildLoginUser(user);
            principal.setClientKey(client.getClientKey());
            principal.setDeviceType(client.getDeviceType());
            SaLoginParameter parameter = new SaLoginParameter();
            parameter.setDeviceType(client.getDeviceType());
            parameter.setTimeout(client.getTimeout());
            parameter.setActiveTimeout(client.getActiveTimeout());
            parameter.setExtra(LoginHelper.CLIENT_KEY, client.getClientId());
            LoginHelper.login(principal, parameter);
            LoginVo response = new LoginVo();
            response.setAccessToken(StpUtil.getTokenValue());
            response.setExpireIn(StpUtil.getTokenTimeout());
            response.setClientId(client.getClientId());
            return R.ok(response);
        }
    }
}
