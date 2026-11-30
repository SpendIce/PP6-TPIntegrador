package io.github.spendice.linkshortener;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Recorrido principal sobre la API HTTP con PostgreSQL real
 * (Testcontainers, ADR 0004): creación, respuesta del contrato,
 * persistencia y redirección. La infraestructura compartida está en
 * {@link HttpApiFixture}.
 */
class LinkApiHttpTest extends HttpApiFixture {

    @Test
    void creaAsignacionYDevuelveEnlacePublicoConVencimiento() throws Exception {
        Instant before = Instant.now();

        HttpResponse<String> response = postJson("{\"destination\":\"https://docs.ejemplo.com/a?x=1#s\"}");

        assertThat(response.statusCode()).isEqualTo(201);
        JsonNode body = json.readTree(response.body());
        String alias = body.get("alias").asText();
        assertThat(alias).hasSize(1).matches("[1-9A-HJ-NP-Za-km-z]");
        assertThat(body.get("shortUrl").asText()).isEqualTo(PUBLIC_BASE + "/" + alias);
        Instant expiresAt = Instant.parse(body.get("expiresAt").asText());
        assertThat(expiresAt)
                .isAfter(before.plus(Duration.ofMinutes(59)))
                .isBefore(Instant.now().plus(Duration.ofMinutes(61)));
        assertThat(body.get("reuseNotice").asText()).contains("reutilizarse");

        List<Map<String, Object>> rows = db.queryForList(
                "SELECT a.destino, a.creada_en, a.vence_en, al.asignacion_actual_id, a.id"
                        + " FROM asignacion a JOIN alias al ON al.codigo = a.alias_codigo"
                        + " WHERE a.alias_codigo = ?", alias);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("destino")).isEqualTo("https://docs.ejemplo.com/a?x=1#s");
        assertThat(rows.get(0).get("asignacion_actual_id")).isEqualTo(rows.get(0).get("id"));
    }

    @Test
    void redirige302ConDestinoVerbatimYNoStore() throws Exception {
        String destination = "https://usuario:clave@ejemplo.com:8443/ruta%20x?a=1&b=2#frag";
        String alias = createAliasFor(destination);

        HttpResponse<String> redirect = get("/" + alias);

        assertThat(redirect.statusCode()).isEqualTo(302);
        assertThat(redirect.headers().firstValue("Location")).contains(destination);
        assertThat(redirect.headers().firstValue("Cache-Control")).contains("no-store");
    }

    @Test
    void aliasDesconocidoDevuelve404ConMensajeAcordado() throws Exception {
        HttpResponse<String> response = get("/zz9");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("Este enlace no existe o venció");
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
    }

    @Test
    void la404UsaLasHojasDelTemaConRutaAbsoluta() throws Exception {
        // Con ruta relativa, la misma página servida en /{namespace}/{alias}
        // pediría /{namespace}/tema.css y quedaría sin estilos.
        for (String ruta : List.of("/zz9", "/nadie/inexistente")) {
            HttpResponse<String> response = get(ruta);
            assertThat(response.statusCode()).isEqualTo(404);
            assertThat(response.body())
                    .contains("<link rel=\"stylesheet\" href=\"/tema.css\">")
                    .contains("<link rel=\"stylesheet\" href=\"/styles.css\">")
                    .contains("El enlace que buscás no existe o su vigencia terminó.")
                    .contains("href=\"/\"");
        }
        for (String hoja : List.of("/tema.css", "/styles.css")) {
            HttpResponse<String> response = get(hoja);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                    tipo -> assertThat(tipo).startsWith("text/css"));
        }
    }

    @Test
    void aliasVencidoDevuelveElMismo404() throws Exception {
        // La asignación se crea por API y se vence por SQL, como si su
        // hora ya hubiera pasado: no hay operación pública que la venza.
        String alias = createAliasFor("https://ejemplo.com/viejo");
        Instant ahora = Instant.now();
        db.update("UPDATE asignacion SET creada_en = ?, vence_en = ? WHERE alias_codigo = ?",
                OffsetDateTime.ofInstant(ahora.minus(Duration.ofHours(2)), ZoneOffset.UTC),
                OffsetDateTime.ofInstant(ahora.minus(Duration.ofHours(1)), ZoneOffset.UTC),
                alias);

        HttpResponse<String> response = get("/" + alias);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("Este enlace no existe o venció");
    }

    @Test
    void codigosFueraDelAlfabetoDevuelven404() throws Exception {
        // El patrón de la ruta solo admite símbolos del alfabeto: un
        // pedido con caracteres ajenos ni siquiera llega a resolverse.
        assertThat(get("/0").statusCode()).isEqualTo(404);
        assertThat(get("/no-es-alias").statusCode()).isEqualTo(404);
    }

    @Test
    void dosCreacionesDelMismoDestinoSonIndependientes() throws Exception {
        String destination = "https://ejemplo.com/repetido";

        JsonNode first = json.readTree(postJson("{\"destination\":\"" + destination + "\"}").body());
        JsonNode second = json.readTree(postJson("{\"destination\":\"" + destination + "\"}").body());

        assertThat(second.get("alias").asText()).isNotEqualTo(first.get("alias").asText());

        List<Long> ids = db.queryForList(
                "SELECT id FROM asignacion WHERE destino = ?", Long.class, destination);
        assertThat(ids).hasSize(2).doesNotHaveDuplicates();
    }

    @Test
    void aceptaDestinoDe8192Caracteres() throws Exception {
        String destination = "https://ejemplo.com/" + "a".repeat(8192 - "https://ejemplo.com/".length());

        HttpResponse<String> response = postJson("{\"destination\":\"" + destination + "\"}");

        assertThat(response.statusCode()).isEqualTo(201);
    }

    @Test
    void rechazaEntradasFueraDelContrato() throws Exception {
        assertError(postJson("{\"destination\":\"\"}"), "EMPTY_DESTINATION");
        assertError(postJson("{}"), "EMPTY_DESTINATION");
        assertError(postJson("{\"destination\":\"ftp://ejemplo.com/a\"}"), "UNSUPPORTED_SCHEME");
        assertError(postJson("{\"destination\":\"https://ejemplo.com/con espacios\"}"),
                "MALFORMED_DESTINATION");
        assertError(postJson("{\"destination\":\"https://ejemplo.com/sección\"}"),
                "MALFORMED_DESTINATION");

        String demasiadoLargo = "https://ejemplo.com/" + "a".repeat(8193 - "https://ejemplo.com/".length());
        assertError(postJson("{\"destination\":\"" + demasiadoLargo + "\"}"), "DESTINATION_TOO_LONG");

        assertError(postJson("{\"destination\":\"" + PUBLIC_BASE + "/propio\"}"), "OWN_ORIGIN");
        assertError(postJson("{\"destination\":\"http://localhost:8080/propio\"}"), "OWN_ORIGIN");
        assertError(postJson("{\"destination\":\"http://127.0.0.1:8080/propio\"}"), "OWN_ORIGIN");

        assertError(postJson("esto no es json"), "INVALID_REQUEST");
    }

    @Test
    void creacionesConcurrentesReservanAliasExclusivos() throws Exception {
        int concurrent = 10;
        var pool = Executors.newFixedThreadPool(concurrent);
        var ready = new CountDownLatch(concurrent);
        var go = new CountDownLatch(1);
        var futures = new ArrayList<Future<HttpResponse<String>>>();
        for (int i = 0; i < concurrent; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                // Timeout en todos los puntos de espera: un hilo trabado
                // falla la prueba en lugar de colgar la suite.
                assertThat(go.await(30, TimeUnit.SECONDS)).isTrue();
                return postJson("{\"destination\":\"https://ejemplo.com/concurrente\"}");
            }));
        }
        assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
        go.countDown();

        Set<String> aliases = new HashSet<>();
        for (Future<HttpResponse<String>> future : futures) {
            HttpResponse<String> response = future.get(60, TimeUnit.SECONDS);
            assertThat(response.statusCode()).isEqualTo(201);
            aliases.add(json.readTree(response.body()).get("alias").asText());
        }
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        // El avance del generador se consume serializado: exactamente los
        // diez primeros códigos, sin duplicados ni huecos.
        assertThat(aliases).containsExactlyInAnyOrder(
                "1", "2", "3", "4", "5", "6", "7", "8", "9", "A");
    }

    @Test
    void laWebSeSirveDesdeElBackend() throws Exception {
        HttpResponse<String> response = get("/");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).contains("text/html");
        assertThat(response.body()).contains("Dirección a acortar");
    }

    @Test
    void laWebReferenciaYSirveLosRecursosDelQr() throws Exception {
        HttpResponse<String> page = get("/");

        assertThat(page.body())
                .contains("vendor/qrcode.js")
                .contains("qr-code.js")
                .contains("qr-image")
                .contains("qr-download");

        HttpResponse<String> lib = get("/vendor/qrcode.js");
        assertThat(lib.statusCode()).isEqualTo(200);
        assertThat(lib.body()).contains("Kazuhiko Arase");

        HttpResponse<String> module = get("/qr-code.js");
        assertThat(module.statusCode()).isEqualTo(200);
        assertThat(module.body()).contains("QrPng");
    }

    private String createAliasFor(String destination) throws Exception {
        JsonNode body = json.readTree(postJson("{\"destination\":\"" + destination + "\"}").body());
        return body.get("alias").asText();
    }
}
