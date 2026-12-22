package br.com.rotina.core;

import br.com.rotina.core.aplicacao.Comparacao;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static br.com.rotina.core.Exemplos.*;
import static org.junit.jupiter.api.Assertions.*;

class TempoTest {
    private static final ZoneId NOVA_YORK = ZoneId.of("America/New_York");

    @Test void limitesExatosEExcesso() {
        List<Periodo> periodos = List.of(HOJE, SEMANA,
                new Periodo(Periodo.Tipo.MES, LocalDate.of(2026, 2, 1)),
                new Periodo(Periodo.Tipo.MES, LocalDate.of(2028, 2, 1)),
                new Periodo(Periodo.Tipo.MES, LocalDate.of(2026, 4, 1)),
                new Periodo(Periodo.Tipo.MES, LocalDate.of(2026, 5, 1)));
        int[] limites = {1440, 10080, 40320, 41760, 43200, 44640};
        for (int i = 0; i < limites.length; i++) {
            Periodo p = periodos.get(i);
            int limite = limites[i];
            assertEquals(limite, p.minutos());
            assertEquals(0, new Organograma(p, Map.of(1L, limite)).livre);
            assertEquals(15, new Organograma(p, Map.of(1L, limite - 15)).livre);
            Organograma.Excesso erro = assertThrows(Organograma.Excesso.class,
                    () -> new Organograma(p, Map.of(1L, limite, 2L, 1)));
            assertEquals(1, erro.minutos);
        }
    }

    @Test void semanaConfiguravelEDiaCompleto() {
        assertEquals(DIA.minusDays(1), Periodo.contendo(Periodo.Tipo.SEMANA, DIA, DayOfWeek.SUNDAY).inicio);
        assertEquals(1440, Intervalo.entre(DIA, 0, 0, true).duracao);
        assertThrows(IllegalArgumentException.class, () -> Intervalo.entre(DIA, 0, 0, false));
        assertThrows(IllegalArgumentException.class, () -> new Configuracao(12, DayOfWeek.MONDAY));
    }

    @Test void anoNovoEMeiaNoite() {
        LocalDate data = LocalDate.of(2026, 12, 31);
        Intervalo sono = Intervalo.entre(data, 1380, 420, false);
        assertEquals(480, sono.duracao);
        assertEquals(60, sono.minutos(Periodo.contendo(Periodo.Tipo.MES, data, DayOfWeek.MONDAY)));
        assertEquals(420, sono.minutos(Periodo.contendo(Periodo.Tipo.MES, data.plusDays(1), DayOfWeek.MONDAY)));
        assertFalse(sono.sobrepoe(new Intervalo(data.plusDays(1), 420, 30)));
        assertTrue(sono.sobrepoe(new Intervalo(data.plusDays(1), 419, 30)));
    }

    @Test void rateioComEmpateEZeroConfirmado() {
        Bloco b = bloco(1, 1380, 120, Bloco.Origem.GERADO);
        assertFalse(b.concluido());
        assertTrue(b.concluir(Realizado.informar(b.horario, 0)).concluido());
        Realizado r = Realizado.informar(b.horario, 61);
        assertEquals(31, r.parcelas.get(0).minutos);
        assertEquals(30, r.parcelas.get(1).minutos);
        assertThrows(IllegalArgumentException.class, () -> Realizado.informar(b.horario, -1));
    }

    @Test void horarioDeVeraoEncurtaTempoDecorrido() {
        LocalDate data = LocalDate.of(2026, 3, 8);
        ZonedDateTime inicio = Realizado.resolver(data.atTime(1, 30), NOVA_YORK, null);
        ZonedDateTime fim = Realizado.resolver(data.atTime(3, 30), NOVA_YORK, null);
        assertEquals(60, Realizado.entre(inicio, fim, null).parcelas.get(0).minutos);
        assertThrows(IllegalArgumentException.class, () -> Realizado.entre(inicio, fim, 120));
        assertThrows(IllegalArgumentException.class, () -> Realizado.resolver(data.atTime(2, 30), NOVA_YORK, null));
    }

    @Test void horaRepetidaExigeDeslocamento() {
        LocalDate data = LocalDate.of(2026, 11, 1);
        LocalDateTime repetida = data.atTime(1, 30);
        assertThrows(IllegalArgumentException.class, () -> Realizado.resolver(repetida, NOVA_YORK, null));
        ZonedDateTime a = Realizado.resolver(repetida, NOVA_YORK, ZoneOffset.ofHours(-4));
        ZonedDateTime b = Realizado.resolver(repetida, NOVA_YORK, ZoneOffset.ofHours(-5));
        assertEquals(60, Realizado.entre(a, b, null).parcelas.get(0).minutos);
        assertEquals(180, Realizado.entre(a.minusHours(1), b.plusHours(1), null).parcelas.get(0).minutos);
    }

    @Test void viagemUsaFusoInicialParaOCorte() {
        ZonedDateTime a = DIA.atTime(23, 0).atZone(ZoneId.of("America/Sao_Paulo"));
        ZonedDateTime b = a.plusMinutes(135).withZoneSameInstant(ZoneId.of("Asia/Tokyo"));
        Realizado r = Realizado.entre(a, b, 135);
        assertEquals(60, r.parcelas.get(0).minutos);
        assertEquals(75, r.parcelas.get(1).minutos);
        assertEquals(DIA.plusDays(1), r.parcelas.get(1).dia);
    }

    @Test void compararSemBaseEComSaldo() {
        Bloco b = bloco(1, 480, 120, Bloco.Origem.MANUAL);
        Organograma plano = new Organograma(HOJE, Map.of(1L, 150));
        Bloco concluido = b.concluir(Realizado.informar(b.horario, 45));
        Comparacao c = Comparacao.porCategoria(HOJE, List.of(concluido), plano).get(1L);
        assertEquals(-625L, c.percentualEmDecimos());
        assertEquals(105, c.saldo());
        assertEquals(-75, c.diferenca());
        assertNull(Comparacao.total(Collections.emptyList()).percentualEmDecimos());
    }

    @Test void realizadoNoDiaSeguinteSemPlano() {
        Bloco b = bloco(1, 480, 120, Bloco.Origem.MANUAL);
        ZonedDateTime a = DIA.plusDays(1).atStartOfDay(ZoneOffset.UTC);
        b = b.concluir(Realizado.entre(a, a.plusMinutes(15), null));
        Periodo amanha = new Periodo(Periodo.Tipo.DIA, DIA.plusDays(1));
        Comparacao c = Comparacao.porCategoria(amanha, List.of(b), null).get(1L);
        assertEquals(0, c.planejado);
        assertEquals(15, c.realizado);
        assertNull(c.percentualEmDecimos());
        assertEquals(15, Comparacao.porCategoria(SEMANA, List.of(b), null).get(1L).realizado);
    }
}
