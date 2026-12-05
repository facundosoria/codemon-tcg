package ar.edu.utn.frc.tup.piii.shared.net;

import jakarta.servlet.http.HttpServletRequest;

/**
 * IP del cliente para decisiones de seguridad (IP de confianza, límite de peticiones).
 *
 * <p>No lee encabezados: {@code server.forward-headers-strategy=native} hace que Tomcat
 * resuelva {@code X-Forwarded-For} solo cuando la conexión viene de un proxy interno,
 * y el Nginx propio reemplaza ese encabezado con la IP que él ve.
 */
public final class ClientIp {

    private ClientIp() {
    }

    public static String from(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
