package br.com.rotina.core;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.validacao.Regras;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static br.com.rotina.core.dominio.Repeticao.Unidade.*;
import static org.junit.jupiter.api.Assertions.*;

class RepeticaoTest {
    private static final LocalDate INICIO = LocalDate.of(2027, 12, 31);
    private static final Compromisso.Horario HORARIO = new Compromisso.Horario(600, 60);

    private Compromisso serie(long id, LocalDate inicio, Repeticao.Unidade unidade, int intervalo) {
        return new Compromisso(id, 1, "Atendimento", 0, HORARIO, inicio, null, Map.of(),
                new Repeticao(unidade, intervalo, inicio));
    }

    @Test void bimestralMantemODiaOriginalDepoisDeMesCurto() {
        var c = serie(1, INICIO, MES, 2);
        assertTrue(c.previsto(INICIO));
        assertFalse(c.previsto(INICIO.minusMonths(2)));
        assertFalse(c.previsto(INICIO.plusMonths(1)));
        assertEquals(LocalDate.of(2028, 2, 29), c.proximaOcorrencia(INICIO.plusDays(1)));
        assertTrue(c.previsto(LocalDate.of(2028, 4, 30)));
        assertTrue(c.previsto(LocalDate.of(2028, 8, 31)));
        assertFalse(c.previsto(LocalDate.of(2028, 8, 30)));
        assertTrue(c.previsto(LocalDate.of(2029, 2, 28)));
    }

    @Test void anoBissextoCancelamentoEValidadeInclusiva() {
        LocalDate base = LocalDate.of(2028, 2, 29);
        var c = new Compromisso(1, 1, "Evento", 0, HORARIO, base, base.plusYears(4),
                Collections.singletonMap(base.plusYears(2), null), new Repeticao(ANO, 2, base));
        assertTrue(c.previsto(LocalDate.of(2030, 2, 28)));
        assertNull(c.ocorrencia(LocalDate.of(2030, 2, 28)));
        assertEquals(base.plusYears(4), c.proximaOcorrencia(base.plusDays(1)));
        assertNull(c.proximaOcorrencia(base.plusYears(4).plusDays(1)));
    }

    @Test void alternaSemanasAPartirDoDomingoConfigurado() {
        LocalDate sexta = INICIO;
        Repeticao r = Repeticao.configurar(SEMANA, "2", sexta, DayOfWeek.SUNDAY, null);
        var c = new Compromisso(1, 1, "Curso", 64 | 16, HORARIO, sexta, null, Map.of(), r);
        assertTrue(c.previsto(sexta));
        assertFalse(c.previsto(sexta.plusDays(2)));
        assertFalse(c.previsto(sexta.plusWeeks(1)));
        assertEquals(sexta.plusDays(9), c.proximaOcorrencia(sexta.plusDays(1)));
        assertEquals(sexta.plusWeeks(2), c.proximaOcorrencia(sexta.plusDays(10)));
    }

    @Test void alterarHorarioSemReiniciarCiclo() {
        var c = serie(1, INICIO, MES, 2);
        LocalDate corte = INICIO.plusDays(15);
        Repeticao r = Repeticao.configurar(MES, "2", corte, DayOfWeek.MONDAY, c.repeticao);
        var nova = new Compromisso(2, 1, "Retorno", 0, new Compromisso.Horario(540, 60),
                corte, null, Map.of(), r);
        assertNull(nova.ocorrencia(INICIO));
        assertEquals(INICIO.plusMonths(2), nova.proximaOcorrencia(corte));
        assertEquals(540, nova.ocorrencia(INICIO.plusMonths(2)).inicio);
        assertEquals(corte, Repeticao.configurar(DIA, "3", corte, DayOfWeek.MONDAY, r).referencia);
    }

    @Test void detectaColisaoFuturaMesmoDepoisDeUmaExcecao() {
        var a = serie(1, INICIO, MES, 2);
        var b = new Compromisso(2, 1, "Outro", 127, HORARIO, INICIO.plusMonths(1), null,
                Collections.singletonMap(INICIO.plusMonths(4), null), new Repeticao(MES, 3, INICIO.plusMonths(1)));
        assertEquals(INICIO.plusMonths(10), Regras.primeiroConflito(a, b));
        assertEquals(INICIO.plusMonths(10), Regras.primeiroConflito(b, a));
        assertNull(Regras.primeiroConflito(a, serie(3, INICIO.plusMonths(1), MES, 2)));
    }

    @Test void intervalosEmDiasComESemConflito() {
        var a = serie(1, INICIO, DIA, 6);
        assertEquals(INICIO.plusDays(12), Regras.primeiroConflito(a, serie(2, INICIO.plusDays(2), DIA, 10)));
        assertNull(Regras.primeiroConflito(a, serie(2, INICIO.plusDays(1), DIA, 10)));
        for (String texto : List.of("0", "10000", "", "-5", "1,5"))
            assertThrows(IllegalArgumentException.class,
                    () -> Repeticao.configurar(DIA, texto, INICIO, DayOfWeek.MONDAY, null));
    }
}
