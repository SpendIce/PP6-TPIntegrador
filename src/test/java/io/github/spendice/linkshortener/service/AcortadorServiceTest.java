package io.github.spendice.linkshortener.service;

import io.github.spendice.linkshortener.config.ShortenerProperties;
import io.github.spendice.linkshortener.service.InvalidDestinationException.Reason;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Reglas de {@link AcortadorService} que se deciden antes de tocar la base:
 * aceptación del destino y forma del alias. Corren sin Spring ni Docker; el
 * {@code EntityManager} es un mock que solo sirve para comprobar que la regla
 * rechaza sin consultar nada. El comportamiento con base real queda en las
 * suites {@code *HttpTest}.
 */
class AcortadorServiceTest {

    private static final String ALFABETO =
            "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";

    private AcortadorService servicio;

    @BeforeEach
    void armarServicio() {
        servicio = new AcortadorService();
        servicio.em = mock(EntityManager.class);
        servicio.clock = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC);
        servicio.properties = new ShortenerProperties(
                URI.create("https://acortador.example"),
                Duration.ofMinutes(60),
                List.of("http://192.168.0.10:8080"),
                List.of("api", "error", "login", "oauth2"),
                ALFABETO,
                40,
                "[1-9A-HJ-NP-Za-km-z]{1,32}");
        servicio.inicializar();
    }

    @AfterEach
    void laReglaNoConsultaLaBase() {
        verifyNoInteractions(servicio.em);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void unDestinoVacioSeRechazaComoObligatorio(String destino) {
        assertRechazo(destino, Reason.EMPTY_DESTINATION);
    }

    @Test
    void unDestinoQueSuperaElMaximoConfiguradoSeRechaza() {
        String base = "https://ejemplo.com/";
        assertRechazo(base + "a".repeat(41 - base.length()), Reason.DESTINATION_TOO_LONG);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://ñandú.com.ar", "https://ejemplo.com/año"})
    void losCaracteresInternacionalesSinCodificarSeRechazan(String destino) {
        assertRechazo(destino, Reason.MALFORMED_DESTINATION);
    }

    @Test
    void unaUrlMalFormadaDevuelveElMensajeFijoDelContrato() {
        assertThatThrownBy(() -> servicio.acortar("https://ejemplo.com/a b"))
                .isInstanceOfSatisfying(InvalidDestinationException.class, rechazo -> {
                    assertThat(rechazo.reason()).isEqualTo(Reason.MALFORMED_DESTINATION);
                    assertThat(rechazo.getMessage())
                            .isEqualTo("La URL de destino no tiene un formato válido.");
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://ejemplo.com", "javascript:alert(1)", "ejemplo.com/ruta"})
    void soloSeAceptanEsquemasHttpYHttps(String destino) {
        assertRechazo(destino, Reason.UNSUPPORTED_SCHEME);
    }

    @Test
    void unaUrlSinHostSeRechaza() {
        assertRechazo("https:///ruta", Reason.MALFORMED_DESTINATION);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://acortador.example/abc",
            "http://ACORTADOR.example:443/abc",
            "https://acortador.example./abc",
            "https://localhost/abc",
            "https://[::1]/abc",
            "http://192.168.0.10:8080/abc",
    })
    void losOrigenesPropiosSeRechazanAunqueCambieLaEscritura(String destino) {
        assertRechazo(destino, Reason.OWN_ORIGIN);
    }

    @ParameterizedTest
    @CsvSource({"0", "O", "I", "l", "abc-1", "''"})
    void unAliasFueraDelAlfabetoSeResuelveVacioSinConsultar(String alias) {
        assertThat(servicio.resolver(alias)).isEmpty();
    }

    private void assertRechazo(String destino, Reason esperado) {
        assertThatThrownBy(() -> servicio.acortar(destino))
                .isInstanceOfSatisfying(InvalidDestinationException.class,
                        rechazo -> assertThat(rechazo.reason()).isEqualTo(esperado));
    }
}
