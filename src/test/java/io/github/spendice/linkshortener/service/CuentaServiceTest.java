package io.github.spendice.linkshortener.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reglas puras de {@link CuentaService}: la sugerencia de namespace del primer
 * login y el tipo efectivo de una sesión. Corren sin Spring ni base; el
 * namespace elegido y sus carreras se prueban por HTTP sobre PostgreSQL.
 */
class CuentaServiceTest {

    private final CuentaService servicio = new CuentaService();

    @ParameterizedTest
    @CsvSource({
            "juan.perez@gmail.com, juan-perez",
            "Juan_Perez@gmail.com, juan-perez",
            "ana..maria@x.com, ana-maria",
            "-raro-@x.com, raro",
            "sin-arroba, sin-arroba",
            "ñandu99@x.com, andu99",
    })
    void laSugerenciaPasaLaParteLocalDelEmailAlFormatoDelNamespace(String email, String esperada) {
        assertThat(servicio.sugerenciaDeNamespace(email)).isEqualTo(esperada);
    }

    @ParameterizedTest
    @CsvSource({"ab@x.com", "@x.com", "ñ@x.com"})
    void unaSugerenciaMasCortaQueElMinimoCaeEnElValorPorDefecto(String email) {
        assertThat(servicio.sugerenciaDeNamespace(email)).isEqualTo("usuario");
    }

    @Test
    void sinEmailLaSugerenciaEsElValorPorDefecto() {
        assertThat(servicio.sugerenciaDeNamespace(null)).isEqualTo("usuario");
    }

    @Test
    void unaSugerenciaLargaSeCortaEnTreintaSinGuionFinal() {
        String sugerencia = servicio.sugerenciaDeNamespace("a".repeat(29) + ".bcd@x.com");

        assertThat(sugerencia).isEqualTo("a".repeat(29));
        assertThat(sugerencia).hasSizeLessThanOrEqualTo(30).doesNotEndWith("-");
    }

    @Test
    void unaSesionSinTipoGuardadoSeTrataComoPrincipal() {
        assertThat(CuentaService.tipoDeSesion(new MockHttpSession()))
                .isEqualTo(CuentaService.TIPO_PRINCIPAL);
    }

    @Test
    void unaSesionVinculadaConservaSuTipo() {
        MockHttpSession sesion = new MockHttpSession();
        sesion.setAttribute(CuentaService.ATRIBUTO_SESION_TIPO, CuentaService.TIPO_VINCULADA);

        assertThat(CuentaService.tipoDeSesion(sesion)).isEqualTo(CuentaService.TIPO_VINCULADA);
    }
}
