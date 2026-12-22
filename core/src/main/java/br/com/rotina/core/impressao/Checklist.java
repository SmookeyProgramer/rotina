package br.com.rotina.core.impressao;

import java.nio.charset.Charset;
import java.text.Normalizer;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static br.com.rotina.core.impressao.Pagina.*;

public final class Checklist {
    static final Charset WIN_ANSI = Charset.forName("windows-1252");
    private static final int TOPO = 33000, LIMITE = 238000;
    private static final int CORPO = 105;
    private final String continuacao, notas, resumo;

    public Checklist(String continuacao, String notas, String resumo) {
        this.continuacao = validar(continuacao);
        this.notas = validar(notas);
        this.resumo = validar(resumo);
    }

    public static String validar(String texto) {
        String normal = Normalizer.normalize(texto, Normalizer.Form.NFC)
                .replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ');
        if (!WIN_ANSI.newEncoder().canEncode(normal)) throw new IllegalArgumentException("FORA_WINANSI");
        for (int i = 0; i < normal.length(); i++)
            if (Character.isISOControl(normal.charAt(i)) && normal.charAt(i) != '\n')
                throw new IllegalArgumentException("CONTROLE_INVALIDO");
        return normal;
    }

    /** Avanço fixo Courier de 600/1000 em. */
    private static int colunas(int largura) {
        return (int) (largura * 7200L / (CORPO * 6L * 25400));
    }

    static List<String> quebrar(String texto, int largura) {
        int max = colunas(largura);
        List<String> linhas = new ArrayList<>();
        for (String paragrafo : validar(texto).split("\n", -1)) {
            int inicio = 0;
            while (paragrafo.length() - inicio > max) {
                int fim = inicio + max;
                int espaco = paragrafo.lastIndexOf(' ', fim);
                if (espaco > inicio) fim = espaco;
                linhas.add(paragrafo.substring(inicio, fim));
                inicio = fim;
                while (inicio < paragrafo.length() && paragrafo.charAt(inicio) == ' ') inicio++;
            }
            linhas.add(paragrafo.substring(inicio));
        }
        return linhas;
    }

    private static String hora(int minutos) {
        return String.format(Locale.ROOT, "%02d:%02d", minutos / 60, minutos % 60);
    }

    private static void texto(List<Elemento> folha, int x, int y, String valor, int corpo) {
        folha.add(new Elemento(Tipo.TEXTO, x, y, 0, 0, corpo, valor));
    }

    private static void linha(List<Elemento> folha, int y) {
        folha.add(new Elemento(Tipo.LINHA, 15000, y, 180000, 0, 0, ""));
    }

    public List<Pagina> paginar(Rascunho rascunho) {
        List<List<Elemento>> folhas = new ArrayList<>();
        List<Elemento> atual = new ArrayList<>();
        folhas.add(atual);
        int y = TOPO;
        Map<String, Integer> totais = new TreeMap<>();
        for (Rascunho.Item item : rascunho.itens()) {
            totais.merge(item.categoria, item.fim - item.inicio, Integer::sum);
            List<String> nomes = quebrar(item.categoria, 39000);
            List<String> tarefas = quebrar(item.tarefa, 101000);
            int total = Math.max(nomes.size(), tarefas.size());
            for (int i = 0; i < total; ) {
                if (y != TOPO && y + 2000L + (total - i) * 5000L > LIMITE) {
                    atual = new ArrayList<>();
                    folhas.add(atual);
                    y = TOPO;
                }
                int n = Math.min(total - i, (LIMITE - y - 2000) / 5000);
                if (i == 0) atual.add(new Elemento(Tipo.CAIXA, 15000, y + 1000, 4000, 4000, 0, ""));
                else texto(atual, 15000, y + 4400, continuacao, CORPO);
                texto(atual, 23000, y + 4400, hora(item.inicio) + "–" + hora(item.fim), CORPO);
                for (int j = 0; j < n; j++, i++) {
                    if (i < nomes.size()) texto(atual, 53000, y + 4400, nomes.get(i), CORPO);
                    if (i < tarefas.size()) texto(atual, 93000, y + 4400, tarefas.get(i), CORPO);
                    y += 5000;
                }
                y += 2000;
            }
        }
        StringBuilder rodape = new StringBuilder(resumo);
        totais.forEach((nome, min) -> rodape.append("  ").append(nome).append(' ').append(hora(min)));
        List<String> linhas = quebrar(rodape.toString(), 180000);
        int quantidade = folhas.size();
        if (linhas.size() > 3) quantidade += (linhas.size() - 3 + 39) / 40;
        while (folhas.size() < quantidade) folhas.add(new ArrayList<>());
        List<Pagina> paginas = new ArrayList<>();
        String data = rascunho.dia.format(DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT));
        int proxima = 0;
        for (int i = 0; i < folhas.size(); i++) {
            List<Elemento> folha = folhas.get(i);
            boolean extra = i > 0 && folha.isEmpty();
            texto(folha, 15000, 24000, data, 150);
            texto(folha, 155000, 24000, (i + 1) + " / " + quantidade, 120);
            linha(folha, 29000);
            linha(folha, LIMITE);
            if (linhas.size() <= 3) proxima = 0;
            if (extra || i == 0 || linhas.size() <= 3) {
                int inicio = extra ? TOPO : LIMITE;
                int quantidadeLinhas = Math.min(extra ? 40 : 3, linhas.size() - proxima);
                for (int j = 0; j < quantidadeLinhas; j++)
                    texto(folha, 15000, inicio + 5000 * (j + 1), linhas.get(proxima++), CORPO);
            }
            texto(folha, 15000, 260000, notas, CORPO);
            for (int pauta = 267000; pauta <= 282000; pauta += 7500) linha(folha, pauta);
            paginas.add(new Pagina(folha));
        }
        return Collections.unmodifiableList(paginas);
    }
}
