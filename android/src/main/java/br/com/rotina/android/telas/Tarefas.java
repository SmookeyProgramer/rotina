package br.com.rotina.android.telas;

import android.widget.*;
import br.com.rotina.android.R;
import br.com.rotina.core.aplicacao.ListaTarefas.Grupo;
import br.com.rotina.core.dominio.Tarefa;
import br.com.rotina.core.tempo.Periodo;
import java.time.LocalDate;
import java.util.*;
import static br.com.rotina.android.telas.Textos.*;

final class Tarefas extends Ui {
    private final Dados d;

    Tarefas(MainActivity app) {
        super(app);
        d = app.d;
    }

    void mostrar() {
        adicionar(titulo(t("tarefasFeitas", d.lista.feitas, d.lista.total)));
        adicionar(info(t(d.plano == null ? "listaSemPlano" : "listaDica")));
        if (d.periodo.tipo != Periodo.Tipo.DIA) adicionar(info(t("listaDatas")));
        for (Grupo g : d.lista.grupos) {
            adicionar(() -> {
                String resumo = g.cota == null ? t("duracaoLivre", tempo(g.atribuido))
                        : t("duracaoCota", tempo(g.atribuido), tempo(g.cota));
                if (g.categoria == null && g.atribuido == 0) resumo = t("avulsasDica");
                Button nova = botao(t("novaTarefa"), () -> editar(g,null));
                nova.setContentDescription(t("novaTarefa") + " · " + nome(g));
                LinearLayout nome = linha();
                if (g.categoria != null) nome.addView(ponto(g.categoria));
                nome.addView(flex(titulo(nome(g))));
                if (!g.tarefas.isEmpty()) nome.addView(info(g.feitas + "/" + g.tarefas.size()));
                return cartao(nome, g.cota != null && g.atribuido > g.cota ? alerta(resumo) : info(resumo), nova);
            });
            for (Tarefa tarefa : g.tarefas) adicionar(() -> item(g,tarefa));
        }
        if (d.periodo.tipo == Periodo.Tipo.DIA && d.lista.total > 0)
            adicionar(botao(t("apagarLista"), () -> confirmar(t("confirmarLista", DATA.format(d.periodo.inicio)),
                    () -> a.salvar(db -> db.apagarChecklistDiaria(d.periodo.inicio)))));
        a.raiz.acoes.addView(partes(botao(t("ORGANOGRAMAS"), () -> a.ir(Tela.ORGANOGRAMAS)),
                principal(t("IMPRIMIR"), () -> a.ir(Tela.IMPRIMIR))));
    }

    private String nome(Grupo g) { return g.categoria == null ? t("avulsas") : g.categoria.nome; }

    private LinearLayout item(Grupo grupo, Tarefa tarefa) {
        CheckBox feita = new CheckBox(a);
        feita.setText(tarefa.identificacao());
        feita.setTextColor(cor(tarefa.concluida ? R.color.secundaria : R.color.tinta));
        feita.setTextSize(17);
        feita.setChecked(tarefa.concluida);
        feita.setContentDescription(nome(grupo) + " · " + tarefa.identificacao());
        clique(feita, () -> a.salvar(db -> db.salvarTarefa(tarefa.alternar()),db -> db.salvarTarefa(tarefa)));
        LinearLayout quadro = cartao(feita);
        if (!tarefa.nota.isEmpty()) quadro.addView(info(tarefa.nota));
        if (d.periodo.tipo != Periodo.Tipo.DIA)
            quadro.addView(info(tarefa.dia == null ? t("semDiaLista") : DATA.format(tarefa.dia)));
        LinearLayout acoes = linha();
        if (tarefa.minutos != null) acoes.addView(info(tempo(tarefa.minutos)));
        acoes.addView(flex(botao(t("editar"), () -> editar(grupo,tarefa))));
        acoes.addView(flex(botao(t("excluir"), () -> confirmar(t("perguntaTarefa", tarefa.titulo),
                () -> a.salvar(db -> db.excluirTarefa(tarefa))))));
        quadro.addView(acoes);
        return quadro;
    }

    private void editar(Grupo grupo, Tarefa item) {
        Formulario f = new Formulario(t(item == null ? "novaTarefa" : "editarTarefa"));
        EditText nome = f.entrada(t("titulo"), item == null ? "" : item.titulo);
        List<String> nomes = new ArrayList<>(), icones = new ArrayList<>();
        for (Grupo g : d.lista.grupos) nomes.add(nome(g));
        for (Tarefa.Icone i : Tarefa.Icone.values()) icones.add(t("fig." + i.name()));
        Spinner categoria = f.escolha(t("categoria"), nomes, d.lista.grupos.indexOf(grupo));
        Spinner icone = f.escolha(t("iconeTarefa"), icones, item == null ? 0 : item.icone.ordinal());
        EditText nota = f.entrada(t("notaTarefa"), item == null ? "" : item.nota);
        nota.setSingleLine(false);
        nota.setMinLines(2);
        EditText tempo = f.entrada(t("tempoTarefa"), item == null || item.minutos == null ? "" : hora(item.minutos));
        EditText dia = d.periodo.tipo == Periodo.Tipo.DIA ? null : f.dataCampo(t("dataTarefa"), item == null ? null : item.dia);
        f.abrir(t("salvar"), () -> {
            LocalDate data = dia == null || valor(dia).isEmpty() ? null : lerData(valor(dia));
            Tarefa nova = new Tarefa(item == null ? 0 : item.id, d.periodo,
                    d.lista.grupos.get(categoria.getSelectedItemPosition()).id(), data, valor(nome), valor(nota),
                    Tarefa.Icone.values()[icone.getSelectedItemPosition()], Tarefa.duracao(valor(tempo)),
                    item != null && item.concluida);
            a.salvar(db -> db.salvarTarefa(nova));
        });
    }
}
