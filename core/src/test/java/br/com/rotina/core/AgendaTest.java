package br.com.rotina.core;

import br.com.rotina.core.aplicacao.Agenda;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Gerador;
import br.com.rotina.core.impressao.Rascunho;
import br.com.rotina.core.tempo.Intervalo;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static br.com.rotina.core.Exemplos.*;
import static org.junit.jupiter.api.Assertions.*;

final class AgendaTest {
    @Test void rascunhoSoAplicaTextoHorarioERemocaoPermitida() {
        Bloco a = bloco(1, 600, 60, Bloco.Origem.GERADO);
        Bloco b = bloco(2, 700, 20, Bloco.Origem.MANUAL);
        List<Bloco> agenda = List.of(a, b);
        Rascunho r = new Rascunho(DIA, agenda, Map.of(1L, ESTUDO));
        r.mover(0, 1);
        r.editar(1, "Nome impresso", a.titulo, 600, 660);
        assertThrows(IllegalStateException.class, () -> new Agenda.Alteracoes(r, agenda, 15));
        r.editar(1, "Revisão", 605, 665);
        assertThrows(IllegalArgumentException.class, () -> new Agenda.Alteracoes(r, agenda, 15));
        r.editar(1, "Revisão", 615, 675);
        r.remover(0);
        var mudancas = new Agenda.Alteracoes(r, agenda, 15);
        assertEquals(List.of(b), mudancas.remover);
        assertEquals("Revisão", mudancas.editar.get(0).titulo);
        assertEquals(a.categoria, mudancas.editar.get(0).categoria);
        assertEquals(600, a.horario.inicio);
        Bloco feito = b.concluir(Realizado.informar(b.horario, 20));
        assertThrows(IllegalStateException.class, () -> new Agenda.Alteracoes(r, List.of(a, feito), 15));
    }

    @Test void projetaNoiteAnteriorSemDuplicarOcorrenciaGravada() {
        Compromisso sono = new Compromisso(3, 2, "Noite", 127,
                new Compromisso.Horario(1380, 480), DIA.minusDays(1), null, Map.of());
        Bloco salvo = new Bloco(4, 2, sono.ocorrencia(DIA), sono.titulo, "", Bloco.Origem.FIXO,
                sono.id, false, false, null);
        var entrada = new Gerador.Entrada(HOJE, Configuracao.PADRAO, Gerador.Modo.REGENERAR, List.of(),
                List.of(SONO), List.of(sono), List.of(salvo), List.of());
        List<Bloco> projetados = Agenda.projetar(entrada);
        assertEquals(2, projetados.size());
        assertEquals(420, projetados.get(0).horario.minutos(HOJE));
        assertTrue(projetados.get(0).id < 0);
        assertSame(salvo, projetados.get(1));
        assertEquals(60, salvo.horario.minutos(HOJE));
        assertEquals(List.of(salvo), entrada.blocos);
    }

    @Test void edicaoSubstituiSerieAnteriorEIndicaDataDaColisao() {
        Compromisso segunda = fixo(1, 1, 1380, 180);
        Compromisso terca = fixo(2, 2, 60, 60);
        assertDoesNotThrow(() -> Agenda.validarSerie(segunda, List.of(fixo(1, 1, 1380, 120))));
        Agenda.Conflito e = assertThrows(Agenda.Conflito.class,
                () -> Agenda.validarSerie(segunda, List.of(terca)));
        assertEquals(DIA.plusDays(1), e.dia);
        assertEquals(terca.titulo, e.titulo);
        assertThrows(Agenda.Conflito.class, () -> Agenda.validarFaixa(segunda, terca.ocorrencia(e.dia), "Aula"));
        assertDoesNotThrow(() -> Agenda.validarFaixa(segunda, new Intervalo(e.dia, 120, 60), "Leitura"));
    }

    @Test void aplicarRascunhoPreservaTrechoForaDoDiaDaFolha() {
        Intervalo noite = new Intervalo(DIA, 1380, 480);
        assertEquals(new Intervalo(DIA, 1350, 510), Agenda.aplicarHorario(noite, DIA, 1350, 1440));
        assertEquals(new Intervalo(DIA, 1380, 420), Agenda.aplicarHorario(noite, DIA.plusDays(1), 0, 360));
        assertThrows(IllegalArgumentException.class, () -> Agenda.aplicarHorario(noite, DIA, 1350, 1425));
        assertThrows(IllegalArgumentException.class, () -> Agenda.aplicarHorario(noite, DIA.plusDays(1), 15, 360));
    }
}
