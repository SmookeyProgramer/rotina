package br.com.rotina.core;

import br.com.rotina.core.aplicacao.Edicao;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.Intervalo;
import br.com.rotina.core.validacao.Regras;
import java.util.*;
import org.junit.jupiter.api.Test;
import static br.com.rotina.core.Exemplos.*;
import static org.junit.jupiter.api.Assertions.*;

class RegrasTest {
    @Test void exclusaoComCadaTipoDeVinculo() {
        Bloco b = bloco(1, 0, 60, Bloco.Origem.MANUAL);
        Organograma o = new Organograma(HOJE, Map.of(1L, 100, 2L, 50));
        assertThrows(IllegalStateException.class, () -> Regras.validarExclusao(1, List.of(b), List.of(), List.of()));
        assertThrows(IllegalStateException.class, () -> Regras.validarExclusao(1, List.of(), List.of(o), List.of()));
        assertThrows(IllegalStateException.class, () -> Regras.validarExclusao(1, List.of(), List.of(), List.of(fixo(1, 1, 0, 60))));
        Regras.validarExclusao(3, List.of(b), List.of(o), List.of());
        assertEquals(Map.of(2L, 150), o.reatribuir(1, 2).cotas);
        assertTrue(ESTUDO.arquivar().arquivada);
    }

    @Test void nomesNormalizadosECor() {
        Categoria a = new Categoria(1, "  AÇÃO ", "#abcdef", false, null, null, null, null);
        Categoria b = new Categoria(2, "ac\u0327a\u0303o", "#000000", false, null, null, null, null);
        assertEquals("#ABCDEF", a.cor);
        assertThrows(IllegalArgumentException.class, () -> Regras.validarNome(a, List.of(b)));
        assertThrows(IllegalArgumentException.class, () -> categoria(3, 0, 30, 60, 20));
    }

    @Test void serieInfinitaExcecaoECruzamentoDeDia() {
        Compromisso a = fixo(1, 1, 1380, 120);
        Compromisso b = fixo(2, 2, 45, 30);
        assertEquals(DIA.plusDays(1), Regras.primeiroConflito(a, b));
        Compromisso c = new Compromisso(1, 1, "Sono", 1, a.padrao, DIA, null,
                Collections.singletonMap(DIA, null));
        assertNull(c.ocorrencia(DIA));
        assertEquals(DIA.plusDays(8), Regras.primeiroConflito(c, b));
        assertNull(Regras.primeiroConflito(c, fixo(3, 2, 60, 30)));
    }

    @Test void alteracaoExcepcionalPodeCriarConflito() {
        Compromisso a = new Compromisso(1, 1, "Curso", 1, new Compromisso.Horario(600, 30), DIA, DIA,
                Map.of(DIA, new Compromisso.Horario(300, 45)));
        assertEquals(DIA, Regras.primeiroConflito(a, fixo(2, 1, 330, 45)));
        assertNull(a.ocorrencia(DIA.plusWeeks(1)));
    }

    @Test void bloquearManualAntesMesmoDeMaterializarFixo() {
        Bloco b = bloco(1, 630, 60, Bloco.Origem.MANUAL);
        assertThrows(IllegalArgumentException.class, () -> Regras.validarEdicao(b, List.of(), List.of(fixo(1, 1, 600, 60))));
        Regras.validarEdicao(b, List.of(), List.of(fixo(1, 1, 600, 30)));
    }

    @Test void dividirNaMeiaNoiteEPreservarTrava() {
        Bloco b = bloco(1, 1380, 180, Bloco.Origem.GERADO).travar(true);
        List<Bloco> partes = Edicao.dividir(b, 60, 2);
        assertTrue(partes.get(0).editado);
        assertTrue(partes.get(1).travado);
        assertEquals(new Intervalo(DIA.plusDays(1), 0, 120), partes.get(1).horario);
        Bloco feito = b.concluir(Realizado.informar(b.horario, 180));
        assertThrows(IllegalArgumentException.class, () -> Edicao.dividir(feito, 60, 2));
        assertThrows(IllegalArgumentException.class, () -> Edicao.reservarRemocao(feito, List.of()));
    }

    @Test void unirReservasERecortarSomenteTrechoEscolhido() {
        Bloco b = bloco(1, 1380, 120, Bloco.Origem.MANUAL);
        List<Intervalo> reservas = Edicao.reservarRemocao(b, List.of(new Intervalo(DIA, 1370, 15)));
        assertEquals(List.of(new Intervalo(DIA, 1370, 70), new Intervalo(DIA.plusDays(1), 0, 60)), reservas);
        assertEquals(List.of(new Intervalo(DIA, 1370, 10), new Intervalo(DIA, 1395, 45),
                new Intervalo(DIA.plusDays(1), 0, 60)), Edicao.faixas(reservas, new Intervalo(DIA, 1380, 15)));
    }
}
