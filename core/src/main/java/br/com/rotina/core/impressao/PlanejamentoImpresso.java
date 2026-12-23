package br.com.rotina.core.impressao;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.Periodo;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import static br.com.rotina.core.impressao.Pagina.*;

/** Composição em milésimos de milímetro para prévia, papel e PDF nas duas plataformas. */
public final class PlanejamentoImpresso {
    private static final int TOPO = 32500, FIM = 252000, PASSO = 5000;
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);
    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("EEEE, dd/MM", Locale.forLanguageTag("pt-BR"));
    private final Function<String,String> textos;
    private final List<List<Elemento>> folhas = new ArrayList<>();
    private List<Elemento> folha;
    private int y;

    public PlanejamentoImpresso(Function<String,String> textos) { this.textos = textos; }

    public List<Pagina> montar(Periodo periodo, Organograma plano, Map<Long,Categoria> categorias,
                               List<Bloco> blocos, Rascunho rascunho, List<Tarefa> tarefas,
                               Map<LocalDate,String> notas) {
        boolean semanal = periodo.tipo == Periodo.Tipo.SEMANA;
        if (!semanal && periodo.tipo != Periodo.Tipo.DIA) throw new IllegalArgumentException("TAREFA_DATA");
        folhas.clear();
        nova();
        if (plano != null && !plano.cotas.isEmpty()) {
            secao(t("planoFolha"));
            List<String> valores = new ArrayList<>();
            plano.cotas.forEach((id, min) -> valores.add(categorias.get(id).nome + " " + duracao(min)));
            paragrafo(String.join("   /   ", valores), false, false);
        }
        if (semanal) {
            boolean primeira = true;
            for (Tarefa item : tarefas) if (item.dia == null) {
                if (primeira) secao(t("semDataFolha"));
                primeira = false;
                tarefa(item, categorias);
            }
        }
        for (LocalDate dia = periodo.inicio; dia.isBefore(periodo.fim()); dia = dia.plusDays(1)) {
            boolean temSecao = false;
            if (semanal) {
                // Uma ocorrência que atravessa a meia-noite é impressa somente na data inicial.
                for (Bloco b : blocos) {
                    boolean anterior = b.horario.dia.isBefore(periodo.inicio);
                    if (!(anterior ? dia.equals(periodo.inicio) : dia.equals(b.horario.dia))) continue;
                    if (!temSecao) secao(DIA.format(dia));
                    temSecao = true;
                    int fim = b.horario.inicio + b.horario.duracao;
                    String faixa = anterior ? "00:00–" + hora(fim - 1440) + " · " + t("anteriorFolha")
                            : hora(b.horario.inicio) + "–" + (fim > 1440 ? hora(fim - 1440) + " +1" : hora(fim));
                    bloco(faixa, categorias.get(b.categoria).nome, b.titulo, b.origem == Bloco.Origem.FIXO, b.concluido());
                }
            } else {
                List<Rascunho.Item> itens = rascunho.itens();
                if (!itens.isEmpty()) secao(t("horariosFolha"));
                for (Rascunho.Item i : itens)
                    bloco(hora(i.inicio) + "–" + hora(i.fim), i.categoria, i.tarefa, i.fixo, i.concluido);
            }
            for (Tarefa item : tarefas) if (dia.equals(item.dia)) {
                if (!temSecao) secao(semanal ? DIA.format(dia) : t("listaFolha"));
                temSecao = true;
                tarefa(item, categorias);
            }
            if (notas.containsKey(dia)) {
                if (semanal && !temSecao) secao(DIA.format(dia));
                paragrafo(t("anotacoes") + " · " + notas.get(dia), false, false);
            }
        }
        if (!semanal && !rascunho.itens().isEmpty()) {
            Map<String,Integer> totais = new LinkedHashMap<>();
            for (Rascunho.Item i : rascunho.itens()) totais.merge(i.categoria,i.fim-i.inicio,Integer::sum);
            List<String> valores = new ArrayList<>();
            totais.forEach((nome,min) -> valores.add(nome + " " + duracao(min)));
            secao(t("resumo") + " · " + t("horariosFolha"));
            paragrafo(String.join("   /   ", valores),false,false);
        }
        if (folhas.size() == 1 && folha.isEmpty()) paragrafo(t("semBlocos"),false,false);
        String titulo = semanal ? t("folhaSemana") + "   " + DATA.format(periodo.inicio) + " – "
                + DATA.format(periodo.fim().minusDays(1)) : DIA.format(periodo.inicio) + "/" + periodo.inicio.getYear();
        List<Pagina> resultado = new ArrayList<>();
        for (int n = 0; n < folhas.size(); n++) {
            folha = folhas.get(n);
            texto(15000,22500,titulo,150);
            texto(160000,22500,(n + 1) + " / " + folhas.size(),110);
            traco(15000,27500,180000,0);
            traco(15000,255000,180000,0);
            texto(15000,261000,t("anotacoes"),105);
            for (int pauta=268000; pauta<=282000; pauta+=7000) traco(15000,pauta,180000,0);
            resultado.add(new Pagina(folha));
        }
        return Collections.unmodifiableList(resultado);
    }

    private String t(String chave) { return textos.apply(chave); }

    private static String hora(int n) { return String.format(Locale.ROOT, "%02d:%02d", n/60, n%60); }
    private static String duracao(int n) {
        if (n < 60) return n + " min";
        return n/60 + "h" + (n%60 == 0 ? "" : String.format(Locale.ROOT, "%02d", n%60));
    }

    private void bloco(String periodo, String categoria, String titulo, boolean fixo, boolean feito) {
        String linha = periodo + "   " + (fixo ? "[" + t("fixoImpressao") + "] " : "") + categoria;
        paragrafo(linha + (titulo.isEmpty() ? "" : " · " + titulo), true, feito);
    }

    private void tarefa(Tarefa item, Map<Long,Categoria> categorias) {
        String categoria = item.categoria == 0 ? t("avulsas") : categorias.get(item.categoria).nome;
        String tempo = item.minutos == null ? "" : "  (" + duracao(item.minutos) + ")";
        String nota = item.nota.isEmpty() ? "" : "\n    " + item.nota;
        paragrafo(categoria + " · " + item.identificacao() + tempo + nota, true, item.concluida);
    }

    private void nova() {
        folha = new ArrayList<>();
        folhas.add(folha);
        y = TOPO;
    }

    private void texto(int x, int base, String valor, int corpo) {
        folha.add(new Elemento(Tipo.TEXTO, x, base, 0, 0, corpo, Checklist.validar(valor)));
    }

    private void traco(int x, int base, int largura, int altura) {
        folha.add(new Elemento(Tipo.LINHA, x, base, largura, altura, 0, ""));
    }

    private void secao(String nome) {
        if (y + 19000 > FIM) nova();
        if (y != TOPO) y += 1800;
        texto(15000, y + 4400, nome.toUpperCase(Locale.forLanguageTag("pt-BR")), 115);
        y += 7600;
    }

    private void paragrafo(String conteudo, boolean caixa, boolean feito) {
        List<String> linhas = Checklist.quebrar(conteudo, caixa ? 171000 : 180000);
        if (y > TOPO + 7600 && y + linhas.size() * (long) PASSO > FIM && linhas.size() <= 40) nova();
        for (int i = 0; i < linhas.size(); i++) {
            if (y + PASSO > FIM) nova();
            if (caixa && i == 0) {
                folha.add(new Elemento(Tipo.CAIXA,15000,y+500,4000,4000,0,""));
                if (feito) {
                    traco(15600,y+2400,1000,1200);
                    traco(16600,y+3600,1900,-2400);
                }
            } else if (i > 0 && y == TOPO && caixa) texto(15000,y+3900,"»",105);
            texto(caixa ? 23500 : 15000,y+3900,linhas.get(i),105);
            y += PASSO;
        }
        y += 1500;
    }
}
