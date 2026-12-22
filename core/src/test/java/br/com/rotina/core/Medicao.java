package br.com.rotina.core;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Gerador;
import br.com.rotina.core.impressao.*;
import br.com.rotina.core.tempo.*;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static br.com.rotina.core.Exemplos.*;

/** Ensaio descritivo da JVM. Não transformar latências da máquina em asserções JUnit. */
public final class Medicao {
    private Medicao() { }
    private interface Operacao { int executar() throws IOException; }

    private static void medir(String caso, Operacao operacao) throws IOException {
        long[] tempos = new long[20];
        int quantidade = 0;
        for (int i = -5; i < tempos.length; i++) {
            long inicio = System.nanoTime();
            quantidade = operacao.executar();
            long tempo = System.nanoTime() - inicio;
            if (i >= 0) tempos[i] = tempo;
        }
        Arrays.sort(tempos);
        System.out.printf(Locale.ROOT, "%s | %d | mediana %.3f ms | p95 %.3f ms | max %.3f ms%n",
                caso, quantidade, (tempos[9] + tempos[10]) / 2000000.0,
                tempos[18] / 1000000.0, tempos[19] / 1000000.0);
    }

    private static void mes(int passo, String caso) throws IOException {
        Periodo mes = new Periodo(Periodo.Tipo.MES, LocalDate.of(2026, 12, 1));
        boolean saturado = caso.equals("saturado");
        boolean fragmentado = caso.equals("fragmentado");
        List<Categoria> categorias = List.of(ESTUDO, SONO, categoria(3, 480, 720, passo, fragmentado ? 30 : 90));
        Organograma plano = new Organograma(mes, Map.of(1L, (saturado ? 780 : 120) * 31,
                2L, 480 * 31, 3L, 180 * 31));
        List<Intervalo> reservas = new ArrayList<>();
        if (fragmentado) {
            for (int d = 0; d < 31; d++)
                for (int m = 30; m < 1440; m += 60)
                    reservas.add(new Intervalo(mes.inicio.plusDays(d), m, passo));
        }
        Gerador.Entrada entrada = new Gerador.Entrada(mes, new Configuracao(passo, DayOfWeek.MONDAY),
                Gerador.Modo.REGENERAR, List.of(plano), categorias, List.of(fixo(1, 127, 720, 30)),
                List.of(), reservas);
        medir(caso + " " + passo + " min", () -> {
            Gerador.Resultado r = Gerador.simular(entrada);
            if (!r.aplicavel) throw new IllegalStateException("ENTRADA_INVALIDA");
            return r.blocos.size();
        });
    }

    public static void main(String[] args) throws IOException {
        for (int passo : new int[]{15, 5})
            for (String caso : List.of("normal", "saturado", "fragmentado")) mes(passo, caso);
        List<Bloco> blocos = new ArrayList<>();
        for (int i = 0; i < 20; i++) blocos.add(bloco(i + 1, i * 60, 60, Bloco.Origem.MANUAL));
        Rascunho r = new Rascunho(DIA, blocos, Map.of(1L, ESTUDO));
        Checklist layout = new Checklist("»", "Anotações", "Resumo");
        Path saida = Paths.get("build", "reports", "checklist-medicao.pdf");
        Files.createDirectories(saida.getParent());
        medir("PDF (bytes)", () -> {
            List<Pagina> paginas = layout.paginar(r);
            if (paginas.size() != 1) throw new IllegalStateException("PAGINACAO_INESPERADA");
            try (OutputStream fluxo = new BufferedOutputStream(Files.newOutputStream(saida))) {
                Pdf.escrever(paginas, fluxo);
            }
            return (int) Files.size(saida);
        });
    }
}
