package br.com.rotina.desktop.telas;

import br.com.rotina.core.dominio.*;
import br.com.rotina.desktop.sqlite.Banco;
import java.time.*;
import java.util.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;
import static br.com.rotina.desktop.telas.Ui.*;
import static br.com.rotina.desktop.telas.Tela.*;
import java.time.format.TextStyle;

final class Cadastros {
    private final Controlador app;
    private final Dados d;
    Cadastros(Controlador app) { this.app = app; d = app.dados; }

    VBox construir() {
        if (app.tela == AJUSTES) return ajustes();
        app.cabecalho(t("CATEGORIAS"), t("categoriasDica"),
                principal(t("novaCategoria"), () -> editar(null)));
        VBox lista = painel();
        for (Categoria c : d.categorias.values()) {
            String janela = c.inicioJanela == null ? t("semJanela") :
                    hora(c.inicioJanela) + " – " + hora(c.fimJanela);
            if (c.minimo != null) janela += " · " + t("minimo", tempo(c.minimo));
            if (c.maximo != null) janela += " · " + t("maximo", tempo(c.maximo));
            Button arquivar = botao(c.arquivada ? t("restaurar") : t("arquivar"), () -> {
                if (!c.arquivada && !confirmar(t("arquivarDica"))) return;
                Categoria nova = new Categoria(c.id, c.nome, c.cor, !c.arquivada, c.inicioJanela, c.fimJanela, c.minimo, c.maximo);
                app.gravar(db -> db.salvarCategoria(nova), db -> db.salvarCategoria(c));
            }, "link");
            VBox texto = coluna(5, rot(c.nome + (c.arquivada ? " · " + t("arquivada") : ""), "forte"), rot(janela, "muted"));
            lista.getChildren().add(estilo(linha(12, new Circle(9, Color.web(c.cor)), expandir(texto), arquivar,
                    botao(t("editar"), () -> editar(c)), botao(t("excluir"), () -> excluir(c), "perigo")), "item"));
        }
        if (d.categorias.isEmpty()) lista.getChildren().add(rot(t("SEM_CATEGORIA")));
        return coluna(0, rolar(lista));
    }

    private void editar(Categoria c) {
        TextField nome = entrada(c == null ? "" : c.nome);
        ColorPicker cor = new ColorPicker(Color.web(c == null ? "#24796D" : c.cor));
        TextField a = entrada(c == null || c.inicioJanela == null ? "" : hora(c.inicioJanela));
        TextField b = entrada(c == null || c.fimJanela == null ? "" : hora(c.fimJanela));
        TextField min = entrada(c == null || c.minimo == null ? "" : c.minimo.toString());
        TextField max = entrada(c == null || c.maximo == null ? "" : c.maximo.toString());
        new Formulario(c == null ? t("novaCategoria") : t("editarCategoria"), 500, t("salvar"), () -> {
            Categoria nova = new Categoria(c == null ? Banco.NOVO : c.id, nome.getText(),
                    "#" + cor.getValue().toString().substring(2, 8), c != null && c.arquivada,
                    a.getText().isBlank() ? null : minuto(a.getText()), b.getText().isBlank() ? null : minuto(b.getText()),
                    min.getText().isBlank() ? null : numero(min.getText()), max.getText().isBlank() ? null : numero(max.getText()));
            br.com.rotina.core.validacao.Regras.validarNome(nova, d.categorias.values());
            app.gravar(db -> db.salvarCategoria(nova), c == null ? null : db -> db.salvarCategoria(c));
        }).exibir(linha(12, campo(t("nome"), nome), campo(t("cor"), cor)), rot(t("preferencias"), "forte"),
                linha(12, campo(t("janelaDe"), a), campo(t("janelaAte"), b)),
                linha(12, campo(t("duracaoMin"), min), campo(t("duracaoMax"), max)));
    }

    private void excluir(Categoria c) {
        app.consultar(db -> db.vinculos(c.id), n -> {
            if (Arrays.stream(n).sum() == 0) {
                if (confirmar(t("perguntaExcluir", c.nome))) app.gravar(db -> db.excluirCategoriaSemVinculos(c.id));
                return;
            }
            List<Categoria> outras = d.categorias.values().stream().filter(x -> !x.arquivada && x.id != c.id).toList();
            ComboBox<Categoria> destino = escolha(outras, null, x -> x.nome);
            Formulario f = new Formulario(t("COM_VINCULOS"), 550, t("reatribuir"), () -> {
                if (destino.getValue() == null) throw new IllegalArgumentException("CATEGORIA_INVALIDA");
                long id = destino.getValue().id;
                if (confirmar(t("moverVinculos", destino.getValue().nome))) app.gravar(db -> {
                    db.reatribuirVinculos(c.id, id);
                    db.salvarCategoria(c.arquivar());
                });
            });
            f.ok.disableProperty().bind(destino.valueProperty().isNull());
            if (!c.arquivada) f.acoes.getChildren().add(0, botao(t("arquivar"), () -> {
                if (confirmar(t("arquivarDica"))) {
                    f.palco.close();
                    app.gravar(db -> db.salvarCategoria(c.arquivar()), db -> db.salvarCategoria(c));
                }
            }));
            f.exibir(rot(t("vinculos", c.nome, n[0], n[1], n[2])), campo(t("destino"), destino));
        });
    }

    private VBox ajustes() {
        app.cabecalho(t("AJUSTES"), t("ajustesDica"));
        ComboBox<Integer> passo = escolha(List.of(5,10,15,30), d.config.passo, p -> p + " " + t("min"));
        ComboBox<DayOfWeek> primeiro = escolha(Arrays.asList(DayOfWeek.values()), d.config.primeiroDia,
                dia -> maiuscula(dia.getDisplayName(TextStyle.FULL, BR)));
        VBox ajustes = painel(rot(t("calendario"), "titulo2"),
                linha(12, campo(t("granularidade"), passo), campo(t("primeiroDia"), primeiro)),
                rot(t("historico"), "muted"),
                principal(t("salvar"), () -> {
                    Configuracao nova = new Configuracao(passo.getValue(), primeiro.getValue());
                    app.gravar(db -> db.salvarConfiguracao(nova), db -> db.salvarConfiguracao(d.config));
                }));
        return coluna(0, rolar(coluna(16, ajustes, painel(rot(t("aparencia"), "titulo2"),
                rot(t("tema"), "muted"), rot(t("atalhos"))),
                painel(rot(t("offline"), "titulo2"), rot(t("privacidade"), "muted")))));
    }
}
