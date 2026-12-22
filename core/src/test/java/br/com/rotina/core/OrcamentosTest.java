package br.com.rotina.core;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Orcamentos;
import br.com.rotina.core.tempo.Periodo;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static br.com.rotina.core.Exemplos.*;
import static org.junit.jupiter.api.Assertions.*;

class OrcamentosTest {
    private static final Periodo MES = Periodo.contendo(Periodo.Tipo.MES, DIA, DayOfWeek.MONDAY);

    private Orcamentos.Escolha resolver(Periodo destino, Organograma... planos) {
        return Orcamentos.resolver(destino, Configuracao.PADRAO, Arrays.asList(planos)).orElseThrow();
    }

    @Test void diretoVazioTemPrioridadeEAvisaDivergencia() {
        Organograma diario = new Organograma(HOJE, Map.of());
        Organograma semanal = new Organograma(SEMANA, Map.of(1L, 210));
        Orcamentos.Escolha e = resolver(HOJE, semanal, diario);
        assertFalse(e.convertida());
        assertSame(diario, e.plano);
        assertEquals(Set.of(1L), e.divergentes);
    }

    @Test void maioresRestosPorIdESobraFracionaria() {
        Organograma semanal = new Organograma(SEMANA, Map.of(1L, 105, 2L, 165));
        Orcamentos.Escolha e = Orcamentos.resolver(HOJE, new Configuracao(10, DayOfWeek.MONDAY),
                List.of(semanal)).orElseThrow();
        assertEquals(Map.of(1L, 10, 2L, 20), e.plano.cotas);
        assertEquals(60 * e.denominador, 7 * e.residuoNumerador);
        Organograma empate = new Organograma(SEMANA, Map.of(2L, 60, 1L, 60));
        assertEquals(Map.of(1L, 15, 2L, 0), resolver(HOJE, empate).plano.cotas);
    }

    @Test void passoAdicionalVaiParaMaiorRestoMesmoComIdMaior() {
        Organograma semanal = new Organograma(SEMANA, Map.of(1L, 165, 2L, 125));
        Orcamentos.Escolha e = Orcamentos.resolver(HOJE, new Configuracao(10, DayOfWeek.MONDAY),
                List.of(semanal)).orElseThrow();
        assertEquals(Map.of(1L, 20, 2L, 20), e.plano.cotas);
        assertEquals(10 * e.denominador, 7 * e.residuoNumerador);
    }

    @Test void mesParaDiaESemanaParaDia() {
        Organograma mensal = new Organograma(MES, Map.of(1L, 930));
        Organograma semanal = new Organograma(SEMANA, Map.of(1L, 420));
        assertEquals(30, resolver(HOJE, mensal).plano.cotas.get(1L));
        assertEquals(60, resolver(HOJE, mensal, semanal).plano.cotas.get(1L));
    }

    @Test void diarioParaSemanaEMesESemanalParaMes() {
        Organograma diario = new Organograma(HOJE, Map.of(1L, 45));
        assertEquals(315, resolver(SEMANA, diario).plano.cotas.get(1L));
        Periodo primeiroDia = new Periodo(Periodo.Tipo.DIA, MES.inicio);
        Periodo primeiraSemana = Periodo.contendo(Periodo.Tipo.SEMANA, MES.inicio, DayOfWeek.MONDAY);
        Organograma dia = new Organograma(primeiroDia, Map.of(1L, 30));
        Organograma semana = new Organograma(primeiraSemana, Map.of(1L, 105));
        assertEquals(930, resolver(MES, dia, semana).plano.cotas.get(1L));
        assertEquals(465, resolver(MES, semana).plano.cotas.get(1L));
    }

    @Test void semanaEntreDoisMesesExigeAmbasAsFontes() {
        Periodo semana = new Periodo(Periodo.Tipo.SEMANA, LocalDate.of(2026, 1, 26));
        Organograma jan = new Organograma(new Periodo(Periodo.Tipo.MES, LocalDate.of(2026, 1, 1)), Map.of(1L, 620));
        Organograma fev = new Organograma(new Periodo(Periodo.Tipo.MES, LocalDate.of(2026, 2, 1)), Map.of(1L, 840));
        assertTrue(Orcamentos.resolver(semana, Configuracao.PADRAO, List.of(jan)).isEmpty());
        Orcamentos.Escolha e = resolver(semana, fev, jan);
        assertEquals(150, e.plano.cotas.get(1L));
        assertEquals(List.of(jan.periodo, fev.periodo), e.fontes);
    }
}
