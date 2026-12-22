package br.com.rotina.core;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Gerador;
import br.com.rotina.core.tempo.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static br.com.rotina.core.Exemplos.*;
import static br.com.rotina.core.geracao.Gerador.*;
import static org.junit.jupiter.api.Assertions.*;

class GeradorTest {
    private Resultado hoje(int cota, List<Compromisso> fixos, List<Bloco> existentes, List<Intervalo> reservas) {
        return Gerador.simular(new Entrada(HOJE, Configuracao.PADRAO, Modo.REGENERAR,
                List.of(new Organograma(HOJE, Map.of(1L, cota))), List.of(ESTUDO), fixos, existentes, reservas));
    }

    @Test void semFonteNaoApagaNada() {
        Bloco b = bloco(1, 480, 60, Bloco.Origem.GERADO);
        Resultado r = simular(new Entrada(HOJE, Configuracao.PADRAO, Modo.DO_ZERO,
                List.of(), List.of(ESTUDO), List.of(), List.of(b), List.of()));
        assertFalse(r.aplicavel);
        assertEquals(List.of(b), r.blocos);
        assertTrue(r.remover.isEmpty());
        assertEquals(Motivo.SEM_FONTE, r.avisos.get(0).motivo);
    }

    @Test void conflitoEntreFixosBloqueiaComDiagnostico() {
        Resultado r = hoje(60, List.of(fixo(1, 1, 60, 90), fixo(2, 1, 90, 30)), List.of(), List.of());
        assertFalse(r.aplicavel);
        assertEquals(Motivo.CONFLITO, r.avisos.get(0).motivo);
        assertEquals(1L, r.avisos.get(0).primeiro.compromisso);
        assertEquals(2L, r.avisos.get(0).segundo.compromisso);
    }

    @Test void fixoExcedeCotaSemSerRemovido() {
        Resultado r = hoje(15, List.of(fixo(1, 1, 60, 60)), List.of(), List.of());
        assertTrue(r.aplicavel);
        assertEquals(1, r.blocos.size());
        assertEquals(Motivo.EXCESSO, r.avisos.get(0).motivo);
        assertEquals(45, r.avisos.get(0).minutos);
        assertEquals(1380, r.semBlocos);
    }

    @Test void ocorrenciaMaterializadaNaoEhDuplicada() {
        Bloco fixo = new Bloco(55, 1, new Intervalo(DIA, 60, 60), "Aula", "", Bloco.Origem.FIXO,
                1L, false, false, null);
        Resultado r = hoje(60, List.of(fixo(1, 1, 60, 60)), List.of(fixo), List.of());
        assertEquals(List.of(fixo), r.blocos);
        assertTrue(r.avisos.isEmpty());
    }

    @Test void edicoesTravasManuaisEConcluidosSobrevivem() {
        Bloco a = bloco(1, 60, 15, Bloco.Origem.MANUAL);
        Bloco b = bloco(2, 75, 15, Bloco.Origem.GERADO).travar(true);
        Bloco c = bloco(3, 90, 15, Bloco.Origem.GERADO).editar(new Intervalo(DIA, 90, 15), "Ler", "");
        Bloco d = bloco(4, 105, 15, Bloco.Origem.GERADO);
        Bloco feito = d.concluir(Realizado.informar(d.horario, 0));
        Bloco antigo = bloco(5, 180, 30, Bloco.Origem.GERADO);
        List<Bloco> todos = List.of(a, b, c, feito, antigo);
        Organograma o = new Organograma(HOJE, Map.of(1L, 60));
        Resultado r = simular(entrada(o, todos, Modo.REGENERAR));
        assertEquals(List.of(a, b, c, feito), r.blocos);
        assertEquals(List.of(antigo), r.remover);
        Resultado zero = simular(entrada(o, todos, Modo.DO_ZERO));
        assertTrue(zero.blocos.contains(feito));
        assertEquals(List.of(a, b, c, antigo), zero.remover);
        assertEquals(1380, zero.semBlocos);
    }

    @Test void preservarBordaDebitaSoAParteDoDia() {
        Bloco b = bloco(1, 1380, 480, Bloco.Origem.GERADO);
        Resultado r = simular(entrada(new Organograma(HOJE, Map.of(1L, 60)), List.of(b), Modo.DO_ZERO));
        assertEquals(List.of(b), r.blocos);
        assertEquals(1380, r.semBlocos);
    }

    @Test void reservaImpedeReaparecimentoAteGerarDoZero() {
        Intervalo reserva = new Intervalo(DIA, 0, 1440);
        Resultado r = hoje(60, List.of(), List.of(), List.of(reserva));
        assertEquals(60, r.faltas.get(1L));
        assertEquals(1440, r.semBlocos);
        assertEquals(0, r.disponivelNaGrade);
        Resultado zero = simular(new Entrada(HOJE, Configuracao.PADRAO, Modo.DO_ZERO,
                r.entrada.planos, List.of(ESTUDO), List.of(), List.of(), List.of(reserva)));
        assertEquals(1380, zero.semBlocos);
    }

    @Test void cotaImpossivelPorMinimoEPasso() {
        Categoria c = categoria(1, 600, 750, 60, 60);
        Resultado r = simular(new Entrada(HOJE, Configuracao.PADRAO, Modo.REGENERAR,
                List.of(new Organograma(HOJE, Map.of(1L, 75))), List.of(c), List.of(), List.of(), List.of()));
        assertEquals(60, r.blocos.get(0).horario.duracao);
        assertEquals(600, r.blocos.get(0).horario.inicio);
        assertEquals(15, r.faltas.get(1L));
        assertEquals(Motivo.MINIMO, r.avisos.get(0).motivo);
        Resultado resto = hoje(17, List.of(), List.of(), List.of());
        assertEquals(2, resto.faltas.get(1L));
        assertEquals(Motivo.PASSO, resto.avisos.get(0).motivo);
    }

    @Test void ajustarPrimeiroBlocoParaEvitarRestoMenorQueOMinimo() {
        Categoria c = categoria(1, 600, 750, 30, 60);
        Resultado r = simular(new Entrada(HOJE, Configuracao.PADRAO, Modo.REGENERAR,
                List.of(new Organograma(HOJE, Map.of(1L, 75))), List.of(c), List.of(), List.of(), List.of()));
        assertTrue(r.faltas.isEmpty());
        assertEquals(2, r.blocos.size());
        assertEquals(45, r.blocos.get(0).horario.duracao);
        assertEquals(30, r.blocos.get(1).horario.duracao);
    }

    @Test void gradeProtegeFixoComHorarioForaDoPasso() {
        Resultado r = hoje(1440, List.of(fixo(1, 1, 7, 15)), List.of(), List.of());
        assertEquals(15, r.faltas.get(1L));
        assertEquals(15, r.semBlocos);
        assertEquals(0, r.disponivelNaGrade);
        assertEquals(30, r.blocos.get(1).horario.inicio);
    }

    @Test void unicaLacunaDeUmaHoraNaoDeveSerEncurtada() {
        Categoria c = categoria(1, null, null, 30, 60);
        Resultado r = simular(new Entrada(HOJE, Configuracao.PADRAO, Modo.REGENERAR,
                List.of(new Organograma(HOJE, Map.of(1L, 75))), List.of(c), List.of(), List.of(),
                List.of(new Intervalo(DIA, 60, 1380))));
        assertEquals(60, r.blocos.get(0).horario.duracao);
        assertEquals(15, r.faltas.get(1L));
    }

    @Test void fixoSemCotaEArquivadaGeramAvisosDistintos() {
        Resultado r = simular(new Entrada(HOJE, Configuracao.PADRAO, Modo.REGENERAR,
                List.of(new Organograma(HOJE, Map.of(2L, 180))), List.of(SONO.arquivar(), ESTUDO),
                List.of(fixo(1, 1, 0, 60)), List.of(), List.of()));
        assertEquals(1, r.blocos.size());
        assertEquals(Motivo.SEM_COTA, r.avisos.get(0).motivo);
        assertEquals(Motivo.ARQUIVADA, r.avisos.get(1).motivo);
        assertEquals(180, r.faltas.get(2L));
    }

    @Test void cotasSemanaisEquilibradas() {
        Resultado r = simular(entrada(new Organograma(SEMANA, Map.of(1L, 420)), List.of(), Modo.REGENERAR));
        for (int dia = 0; dia < 7; dia++) {
            Periodo p = new Periodo(Periodo.Tipo.DIA, DIA.plusDays(dia));
            assertEquals(60, r.blocos.stream().mapToInt(b -> b.horario.minutos(p)).sum());
        }
    }

    @Test void determinismoEInvariantesDeUmMesComSementeFixa() {
        Random aleatorio = new Random(20261222L);
        Periodo mes = new Periodo(Periodo.Tipo.MES, LocalDate.of(2026, 12, 1));
        List<Categoria> categorias = new ArrayList<>(List.of(SONO, ESTUDO, categoria(3, 510, 600, 15, 60)));
        List<Bloco> blocos = new ArrayList<>();
        for (int d = 0; d < 31; d++)
            blocos.add(new Bloco(d + 1, 1, new Intervalo(mes.inicio.plusDays(d), 720 + aleatorio.nextInt(16), 30),
                    "", "", Bloco.Origem.MANUAL, null, false, false, null));
        List<Organograma> planos = List.of(new Organograma(mes, Map.of(1L, 3720, 2L, 14880, 3L, 1860)));
        Configuracao config = new Configuracao(5, DayOfWeek.MONDAY);
        Resultado a = simular(new Entrada(mes, config, Modo.REGENERAR, planos, categorias, List.of(), blocos, List.of()));
        Collections.shuffle(categorias, aleatorio);
        Collections.shuffle(blocos, aleatorio);
        Resultado b = simular(new Entrada(mes, config, Modo.REGENERAR, planos, categorias, List.of(), blocos, List.of()));
        assertTrue(a.aplicavel);
        assertEquals(a.blocos.size(), b.blocos.size());
        assertEquals(a.faltas, b.faltas);
        assertEquals(a.avisos.size(), b.avisos.size());
        Map<Long, Integer> somas = new TreeMap<>();
        for (int i = 0; i < a.blocos.size(); i++) {
            Bloco x = a.blocos.get(i), y = b.blocos.get(i);
            assertEquals(x.horario, y.horario);
            assertEquals(x.categoria, y.categoria);
            assertEquals(x.id, y.id);
            if (i > 0) assertFalse(a.blocos.get(i - 1).horario.sobrepoe(x.horario));
            assertEquals(x.horario.duracao, x.horario.minutos(mes));
            somas.merge(x.categoria, x.horario.duracao, Integer::sum);
        }
        assertEquals(planos.get(0).cotas, somas);
    }
}
