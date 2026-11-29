package com.segandina.sgi.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import com.segandina.sgi.exception.ErrorRespuesta;
import com.segandina.sgi.service.TokenService;

import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/**
 * Seguridad de la API: sin sesión, JWT HS256 validado por el resource server de Spring Security y
 * autorización por rol.
 * <p>
 * El rol viaja en el claim {@code rol} del token y se convierte en la autoridad {@code ROLE_<rol>}
 * (p. ej. {@code ROLE_Administrador}), por lo que las reglas usan {@code hasRole("Administrador")}.
 * <p>
 * Un token con el claim {@code cambioPendiente} (contraseña temporal) no recibe la autoridad de su rol: solo
 * puede cambiar la contraseña propia y consultar {@code GET /api/auth/yo}; el resto responde 403.
 */
@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

	static final String ADMINISTRADOR = "Administrador";
	static final String SUPERVISOR = "Supervisor";
	static final String VIGILANTE = "Vigilante";

	static final String MENSAJE_SIN_PERMISOS = "No tiene permisos para esta operación";
	static final String MENSAJE_CAMBIO_PENDIENTE = "Debe cambiar su contraseña antes de continuar";

	/**
	 * Cadena de filtros: login público, el resto de {@code /api/**} con token y reglas por rol. El cambio de
	 * contraseña propia ({@code PATCH /api/usuarios/me/contrasena}) se evalúa antes que la regla de
	 * {@code /api/usuarios/**} para que cualquier rol pueda usarlo; la reasignación de zona
	 * ({@code PATCH /api/usuarios/{id}/zona}) también va antes, para el Administrador y el Supervisor. Junto con {@code GET /api/auth/yo}, son las
	 * únicas rutas que acepta un token con cambio de contraseña pendiente. "Mis incidencias"
	 * ({@code GET /api/incidencias/mias}, Vigilante y Administrador) se evalúa antes que el detalle del caso
	 * ({@code GET /api/incidencias/{id}}, los tres roles; el servicio limita al Vigilante a las suyas), y ambos antes
	 * que el historial ({@code GET /api/incidencias/**}, Administrador y Supervisor). El cambio de estado
	 * ({@code POST /api/incidencias/{id}/estados}) es solo de Administrador y Supervisor, igual que las coberturas
	 * temporales ({@code /api/asignaciones-temporales/**}).
	 *
	 * @param http       configurador de Spring Security
	 * @param jsonMapper serializador para las respuestas 401/403
	 * @return la cadena de filtros
	 * @throws Exception si la configuración es inválida
	 */
	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http, JsonMapper jsonMapper) throws Exception {
		http
				.cors(Customizer.withDefaults())
				.csrf(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.sessionManagement(sesion -> sesion.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(auth -> auth
						.requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
						.requestMatchers(HttpMethod.PATCH, "/api/usuarios/me/contrasena").authenticated()
						.requestMatchers(HttpMethod.GET, "/api/auth/yo").authenticated()
						// Reasignación acotada de zona (RF-07): antes de /api/usuarios/**, que es solo del Administrador
						.requestMatchers(HttpMethod.PATCH, "/api/usuarios/*/zona").hasAnyRole(ADMINISTRADOR, SUPERVISOR)
						.requestMatchers(HttpMethod.GET, "/api/catalogos/filtros").hasAnyRole(ADMINISTRADOR, SUPERVISOR)
						.requestMatchers("/api/usuarios/**", "/api/auditoria/**").hasRole(ADMINISTRADOR)
						.requestMatchers("/api/zonas/**", "/api/tipos-evento/**", "/api/niveles-gravedad/**")
								.hasRole(ADMINISTRADOR)
						.requestMatchers("/api/dashboard/**", "/api/reportes/**").hasAnyRole(ADMINISTRADOR, SUPERVISOR)
						// Coberturas temporales (RF-07): crear, cancelar y listar son de Administrador y Supervisor
						.requestMatchers("/api/asignaciones-temporales/**").hasAnyRole(ADMINISTRADOR, SUPERVISOR)
						// Gestión del caso (RF-10): cambiar estados es de Administrador y Supervisor
						.requestMatchers(HttpMethod.POST, "/api/incidencias/*/estados").hasAnyRole(ADMINISTRADOR, SUPERVISOR)
						.requestMatchers(HttpMethod.POST, "/api/incidencias").hasAnyRole(ADMINISTRADOR, VIGILANTE)
						// Corrección por el autor (RF-03): solo quienes registran incidencias
						.requestMatchers(HttpMethod.PUT, "/api/incidencias/*").hasAnyRole(ADMINISTRADOR, VIGILANTE)
						// "Mis incidencias" (RF-04): antes de GET /api/incidencias/**, que es de Administrador y Supervisor
						.requestMatchers(HttpMethod.GET, "/api/incidencias/mias").hasAnyRole(ADMINISTRADOR, VIGILANTE)
						// Detalle del caso (RF-10): los tres roles; que el Vigilante sea el autor lo valida el servicio
						.requestMatchers(HttpMethod.GET, "/api/incidencias/*")
								.hasAnyRole(ADMINISTRADOR, SUPERVISOR, VIGILANTE)
						.requestMatchers(HttpMethod.GET, "/api/incidencias/**").hasAnyRole(ADMINISTRADOR, SUPERVISOR)
						.requestMatchers("/error").permitAll()
						// Exige un rol (no solo token) para que un token con cambio pendiente no pase
						.anyRequest().hasAnyRole(ADMINISTRADOR, SUPERVISOR, VIGILANTE))
				.oauth2ResourceServer(oauth2 -> oauth2
						.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
						.authenticationEntryPoint((request, response, ex) -> escribirError(response, jsonMapper,
								HttpStatus.UNAUTHORIZED, "Debe iniciar sesión o el token no es válido")))
				.exceptionHandling(errores -> errores
						.authenticationEntryPoint((request, response, ex) -> escribirError(response, jsonMapper,
								HttpStatus.UNAUTHORIZED, "Debe iniciar sesión o el token no es válido"))
						.accessDeniedHandler((request, response, ex) -> escribirError(response, jsonMapper,
								HttpStatus.FORBIDDEN, cambioPendiente(SecurityContextHolder.getContext().getAuthentication())
										? MENSAJE_CAMBIO_PENDIENTE
										: MENSAJE_SIN_PERMISOS)));
		return http.build();
	}

	/** Contraseñas con BCrypt (el hash se guarda en {@code usuario.contrasena}). */
	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	/** Firma de tokens con la clave de {@code JWT_SECRET}. */
	@Bean
	public JwtEncoder jwtEncoder(JwtProperties jwtProperties) {
		return NimbusJwtEncoder.withSecretKey(claveSecreta(jwtProperties)).algorithm(MacAlgorithm.HS256).build();
	}

	/** Validación de firma y expiración de los tokens recibidos. */
	@Bean
	public JwtDecoder jwtDecoder(JwtProperties jwtProperties) {
		return NimbusJwtDecoder.withSecretKey(claveSecreta(jwtProperties)).macAlgorithm(MacAlgorithm.HS256).build();
	}

	private static JwtAuthenticationConverter jwtAuthenticationConverter() {
		JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
		roles.setAuthoritiesClaimName(TokenService.CLAIM_ROL);
		roles.setAuthorityPrefix("ROLE_");
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(jwt -> autoridades(jwt, roles));
		return converter;
	}

	// Sin autoridad de rol mientras la contraseña sea temporal
	private static Collection<GrantedAuthority> autoridades(Jwt jwt, JwtGrantedAuthoritiesConverter roles) {
		return Boolean.TRUE.equals(jwt.getClaimAsBoolean(TokenService.CLAIM_CAMBIO_PENDIENTE))
				? List.of()
				: roles.convert(jwt);
	}

	private static boolean cambioPendiente(Authentication autenticacion) {
		return autenticacion instanceof JwtAuthenticationToken token
				&& Boolean.TRUE.equals(token.getToken().getClaimAsBoolean(TokenService.CLAIM_CAMBIO_PENDIENTE));
	}

	private static SecretKey claveSecreta(JwtProperties jwtProperties) {
		return new SecretKeySpec(jwtProperties.secreto().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	private static void escribirError(HttpServletResponse response, JsonMapper jsonMapper, HttpStatus status,
			String mensaje) throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		jsonMapper.writeValue(response.getOutputStream(), ErrorRespuesta.de(status.value(), mensaje, List.of()));
	}

}
