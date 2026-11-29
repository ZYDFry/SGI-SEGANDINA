package com.segandina.sgi.dto.response;

import com.segandina.sgi.model.Usuario;

/**
 * Datos básicos de un usuario para el frontend. No incluye la contraseña.
 *
 * @param idUsuario             id del usuario
 * @param dni                   DNI
 * @param nombres               nombres
 * @param apellidoPaterno       apellido paterno
 * @param apellidoMaterno       apellido materno; puede ser {@code null}
 * @param rol                   nombre del rol (Administrador, Supervisor o Vigilante)
 * @param idZona                zona asignada; {@code null} si no tiene
 * @param debeCambiarContrasena {@code true} si tiene una contraseña temporal y debe cambiarla antes de usar el
 *                              sistema
 * @param cobertura             cobertura temporal vigente (zona que cubre y hasta cuándo); {@code null} si está en su
 *                              zona base o no es Vigilante
 */
public record UsuarioResumenResponse(Long idUsuario, String dni, String nombres, String apellidoPaterno,
		String apellidoMaterno, String rol, Integer idZona, boolean debeCambiarContrasena, CoberturaResponse cobertura) {

	/**
	 * Construye el resumen a partir de la entidad. Debe llamarse dentro de una transacción, porque
	 * {@code rol} y {@code zona} son relaciones LAZY.
	 *
	 * @param usuario   entidad origen
	 * @param cobertura cobertura temporal vigente; {@code null} si no tiene
	 * @return el resumen sin datos sensibles
	 */
	public static UsuarioResumenResponse desde(Usuario usuario, CoberturaResponse cobertura) {
		return new UsuarioResumenResponse(
				usuario.getIdUsuario(),
				usuario.getDni(),
				usuario.getNombres(),
				usuario.getApellidoPaterno(),
				usuario.getApellidoMaterno(),
				usuario.getRol().getNombreRol(),
				usuario.getZona() != null ? usuario.getZona().getIdZona() : null,
				Boolean.TRUE.equals(usuario.getDebeCambiarContrasena()),
				cobertura);
	}

}
