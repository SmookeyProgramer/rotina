package br.com.rotina.desktop.telas;

import br.com.rotina.core.aplicacao.*;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.*;
import java.time.*;
import java.util.*;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;
import static br.com.rotina.desktop.telas.Ui.*;
import static br.com.rotina.desktop.telas.Tela.*;
import javafx.scene.canvas.*;
import javafx.scene.text.TextAlignment;

final class Calendario {
    private final Controlador app;
    private final Dados d;
    private final Blocos editor;

    Calendario(Controlador app) {
        this.app = app;
        d = app.dados;
        editor = new Blocos(app);
    }

    VBox construir() {
        boolean hoje = app.tela == HOJE;
        String titulo = hoje && !app.dia.equals(LocalDate.now()) ? t("dia") : t(app.tela.name());
        String detalhe = hoje ? maiuscula(data(app.dia, "EEEE, d 'de' MMMM 'de' uuuu")) : periodo(d.periodo);
        Button novo = principal(t("novo"), () -> editor.formulario(null, false));
        novo.setGraphic(desenho("mais"));
        app.cabecalho(titulo, detalhe, app.periodoEscolha(false), novo);
        HBox colunas = linha(18);
        colunas.setAlignment(Pos.TOP_LEFT);
        VBox esquerda = coluna(14);
        esquerda.setMinWidth(0);
        if (hoje) {
            esquerda.getChildren().add(semana());
            esquerda.getChildren().add(agenda(app.dia));
        } else if (app.tela == SEMANA) {
            esquerda.getChildren().add(semana());
            for (LocalDate dia = d.periodo.inicio; dia.isBefore(d.periodo.fim()); dia = dia.plusDays(1))
                esquerda.getChildren().add(agenda(dia));
        } else {
            esquerda.getChildren().addAll(mes(), agenda(app.dia));
        }
        VBox direita = coluna(15, resumo());
        direita.setPrefWidth(305);
        direita.setMinWidth(264);
        direita.setMaxWidth(335);
        if (hoje) direita.getChildren().add(notas());
        colunas.getChildren().addAll(expandir(esquerda), direita);
        colunas.setPadding(new Insets(2, 5, 15, 1));
        return coluna(0, rolar(colunas));
    }

    private HBox semana() {
        HBox faixa = estilo(linha(6), "semana");
        Periodo p = Periodo.contendo(Periodo.Tipo.SEMANA, app.dia, d.config.primeiroDia);
        for (int i = 0; i < 7; i++) {
            LocalDate dia = p.inicio.plusDays(i);
            Label nome = rotLinha(data(dia, "EEE").replace(".", "").toUpperCase(BR), "sigla");
            Label numero = rotLinha(data(dia, "dd"), "diaNum");
            VBox par = coluna(4, nome, numero);
            par.setAlignment(Pos.CENTER);
            Button diaBtn = botao("", () -> app.ir(HOJE, dia), "dia");
            diaBtn.setAccessibleText(DATA.format(dia));
            diaBtn.setGraphic(par);
            diaBtn.setMinWidth(38);
            diaBtn.setPrefWidth(74);
            if (dia.equals(app.dia)) estilo(diaBtn, "selecionado");
            else if (dia.equals(LocalDate.now())) estilo(diaBtn, "hoje");
            faixa.getChildren().add(expandir(diaBtn));
        }
        return faixa;
    }

    private VBox mes() {
        GridPane grade = new GridPane();
        grade.setHgap(5);
        grade.setVgap(5);
        for (int i = 0; i < 7; i++) {
            ColumnConstraints col = new ColumnConstraints();
            col.setPercentWidth(100.0 / 7);
            grade.getColumnConstraints().add(col);
            int pos = (d.config.primeiroDia.getValue() - 1 + i) % 7;
            Label nome = rot(data(LocalDate.of(2026, 12, 21).plusDays(pos), "EEE").toUpperCase(BR), "sigla");
            grade.add(nome, i, 0);
            GridPane.setHalignment(nome, HPos.CENTER);
        }
        int offset = (d.periodo.inicio.getDayOfWeek().getValue() - d.config.primeiroDia.getValue() + 7) % 7;
        for (int i = 0; i < d.periodo.dias; i++) {
            LocalDate dia = d.periodo.inicio.plusDays(i);
            Periodo p = new Periodo(Periodo.Tipo.DIA, dia);
            int tempo = d.blocos.stream().mapToInt(b -> b.horario.minutos(p)).sum();
            Button b = botao("", () -> app.ir(MES, dia), "celula");
            if (dia.equals(app.dia)) estilo(b, "selecionado");
            else if (dia.equals(LocalDate.now())) estilo(b, "hoje");
            VBox par = coluna(4, rotLinha(data(dia, "d"), "forte"), rotLinha(tempo > 0 ? tempo(tempo) : "—", "sigla"));
            par.setAlignment(Pos.CENTER);
            b.setGraphic(par);
            b.setAccessibleText(DATA.format(dia) + " · " + tempo(tempo));
            b.setMinWidth(32);
            b.setMaxWidth(Double.MAX_VALUE);
            grade.add(b, (i + offset) % 7, 1 + (i + offset) / 7);
        }
        return painel(grade);
    }

    private VBox agenda(LocalDate dia) {
        Periodo p = new Periodo(Periodo.Tipo.DIA, dia);
        List<Bloco> blocos = d.blocos.stream().filter(b -> b.horario.minutos(p) > 0).toList();
        String titulo = app.tela == HOJE ? t("programacao") : maiuscula(data(dia, "EEE, dd MMM"));
        Button abrir = app.tela == HOJE ? icone("IMPRIMIR", t("imprimirDia"), () -> app.ir(IMPRIMIR, dia))
                : botao(t("verDia"), () -> app.ir(HOJE, dia), "link");
        HBox topo = linha(9, rot(titulo, "titulo2"), rot(String.valueOf(blocos.size()), "badge"), espaco(), abrir);
        VBox agenda = painel(topo);
        if (blocos.isEmpty()) {
            if (app.tela == HOJE) {
                Label dica = rot(t("vazioDica"), "muted");
                dica.setMaxWidth(345);
                dica.setTextAlignment(TextAlignment.CENTER);
                Button organizar = botao(t("definirCotas"), () -> app.navegar(ORGANOGRAMAS), "leve");
                VBox vazio = coluna(13, paisagem(), rot(t("vazioAgenda"), "titulo2"), dica, organizar);
                vazio.setAlignment(Pos.CENTER);
                vazio.setPadding(new Insets(18, 5, 35, 5));
                agenda.getChildren().add(vazio);
            } else agenda.getChildren().add(rot(t("semBlocos"), "muted"));
        } else for (Bloco b : blocos) agenda.getChildren().add(item(b, dia));
        for (Intervalo h : d.entrada.reservas) if (h.dia.equals(dia)) {
            agenda.getChildren().add(linha(6, expandir(rot(t("faixaLivre", faixa(h)), "muted")),
                    botao(t("liberar"), () -> {
                        if (confirmar(t("perguntaLiberar")))
                            app.gravar(db -> db.substituirFaixas(dia, Edicao.faixas(d.entrada.reservas, h)));
                    }, "link")));
        }
        return agenda;
    }

    private HBox item(Bloco b, LocalDate dia) {
        Categoria c = d.categorias.get(b.categoria);
        boolean fixo = b.origem == Bloco.Origem.FIXO;
        String horario = faixa(b.horario);
        if (!dia.equals(b.horario.dia)) horario = "00:00 – " + hora(b.horario.inicio + b.horario.duracao - 1440);
        Label hora = rot(horario, "horario");
        hora.setMinWidth(106);
        Button feito = botao("", () -> editor.alternar(b), "check");
        feito.setAccessibleText(b.concluido() ? t("reabrir") : t("concluir"));
        feito.setTooltip(new Tooltip(feito.getAccessibleText()));
        if (b.concluido()) {
            estilo(feito, "marcado");
            feito.setGraphic(desenho("feito"));
        }
        String marcador = fixo ? t("fixo") : b.travado ? t("travado") : b.editado ? t("editado") : "";
        String info = c.nome + "  ·  " + tempo(b.horario.minutos(new Periodo(Periodo.Tipo.DIA, dia)));
        if (!marcador.isEmpty()) info += "  ·  " + marcador;
        if (b.concluido()) info += "  ·  " + t("feitoEm", tempo(b.realizado.parcelas.stream().mapToInt(p -> p.minutos).sum()));
        Label titulo = rotLinha(d.nome(b), "forte");
        if (b.concluido()) estilo(titulo, "muted");
        VBox centro = coluna(5, titulo, rotLinha(info, "pequeno"));
        centro.setMinWidth(0);
        Button abrir = botao("", () -> editor.formulario(b, false), "bloco");
        abrir.setMinWidth(30);
        abrir.setPrefWidth(210);
        abrir.setAccessibleText(d.nome(b) + " " + info);
        abrir.setGraphic(centro);
        Tooltip dica = new Tooltip(d.nome(b) + "\n" + info + "\n" +
                (b.descricao.isBlank() ? (fixo ? t("FIXOS") : t("arrastar")) : b.descricao));
        dica.setMaxWidth(400);
        dica.setWrapText(true);
        abrir.setTooltip(dica);
        editor.arrastavel(abrir, b, hora);
        Button menu = icone("menu", t("maisAcoes"), () -> editor.menu(b, abrir));
        menu.setOnAction(e -> editor.menu(b, menu));
        return estilo(linha(9, feito, hora, ponto(c), expandir(abrir), menu), "item");
    }

    private VBox notas() {
        TextArea texto = new TextArea(app.notaPendente == null ? d.anotacao : app.notaPendente);
        texto.setAccessibleText(t("anotacoes"));
        texto.setPromptText(t("notaDica"));
        texto.setPrefRowCount(3);
        texto.setPrefColumnCount(14);
        texto.setWrapText(true);
        LocalDate dia = app.dia;
        Button salvar = botao(t("salvar"), () -> {
            String nota = texto.getText();
            if (nota.isBlank() && !d.anotacao.isBlank() && !confirmar(t("apagarNota"))) return;
            app.gravar(db -> db.salvarAnotacao(dia, nota), db -> db.salvarAnotacao(dia, d.anotacao));
        }, "link");
        salvar.disableProperty().bind(texto.textProperty().isEqualTo(d.anotacao));
        texto.textProperty().addListener((obs, anterior, atual) ->
                app.notaPendente = atual.equals(d.anotacao) ? null : atual);
        app.podeSair = () -> salvar.isDisabled() || confirmar(t("descartar"));
        return painel(linha(6, rot(t("anotacoes"), "titulo2"), espaco(), salvar), texto);
    }

    private VBox resumo() {
        Comparacao total = Comparacao.total(d.comparacao.values());
        long concluidos = d.blocos.stream().filter(Bloco::concluido).count();
        long pct = total.planejado == 0 ? 0 : (total.realizado * 100 + total.planejado / 2) / total.planejado;
        Circle base = estilo(new Circle(37, Color.TRANSPARENT), "anel");
        Arc arco = new Arc(0, 0, 37, 37, 90, -Math.min(100, pct) * 3.6);
        arco.setFill(null);
        arco.setStroke(Color.web("#22967e"));
        arco.setStrokeWidth(8);
        arco.setStrokeLineCap(StrokeLineCap.ROUND);
        // A caixa transparente mantém o arco concêntrico mesmo quando está incompleto.
        Rectangle limites = new Rectangle(-41, -41, 82, 82);
        limites.setFill(Color.TRANSPARENT);
        StackPane anel = new StackPane(base, new Group(limites, arco), rot(pct + "%", "titulo2"));
        VBox quantidades = coluna(4, rot(t("planejado"), "pequeno"), rot(tempo(total.planejado), "forte"),
                rot(t("realizado"), "pequeno"), rot(tempo(total.realizado), "forte"));
        VBox box = painel(rot(t("progresso"), "titulo2"), linha(21, anel, quantidades),
                rot(t("concluidos", concluidos, d.blocos.size()), "muted"),
                linha(8, rot(t("diferenca"), "pequeno"), espaco(), rot(delta(total), "forte")),
                botao(t("comparar"), this::detalhes, "link"));
        if (d.plano != null)
            box.getChildren().add(rot(t("livreCotas", tempo(d.plano.livre)), "pequeno"));
        return box;
    }

    private String delta(Comparacao c) {
        Long valor = c.percentualEmDecimos();
        return tempo(c.diferenca()) + " · " + (valor == null ? t("semBase") : percentual(valor));
    }

    private void detalhes() {
        Formulario f = new Formulario(t("comparar"), 630, t("fechar"), null);
        f.acoes.getChildren().remove(1);
        VBox lista = coluna(13, rot(periodo(d.periodo), "muted"));
        for (Categoria c : d.categorias.values()) {
            Comparacao v = d.comparacao.get(c.id);
            if (v != null) lista.getChildren().add(linha(9, ponto(c), expandir(rot(c.nome, "forte")),
                    rot(tempo(v.planejado) + " / " + tempo(v.realizado)), rot(delta(v), "muted")));
        }
        lista.getChildren().add(rot(t("legendaComparacao"), "pequeno"));
        f.exibir(lista);
    }

    private Canvas paisagem() {
        Canvas c = new Canvas(270, 118);
        GraphicsContext g = c.getGraphicsContext2D();
        g.setFill(Color.web("#f4b562"));
        g.fillOval(112, 14, 58, 58);
        String[] formas = {
            "M8 92 Q60 14 138 65 Q212 25 262 92 Z",
            "M8 92 Q60 32 148 75 Q182 86 219 94 L8 94Z",
            "M32 96 Q76 106 149 69 Q230 34 262 93 Q171 115 32 96Z"
        };
        String[] cores = {"#b0dac9", "#5db89e", "#24796d"};
        for (int i = 0; i < formas.length; i++) {
            g.setFill(Color.web(cores[i]));
            g.beginPath();
            g.appendSVGPath(formas[i]);
            g.fill();
        }
        g.setLineWidth(2);
        g.setStroke(Color.web("#356760"));
        g.beginPath();
        g.appendSVGPath("M68 30Q73 30 76 35Q79 30 84 30 M88 20Q92 20 94 24Q96 20 100 20 M202 80V53 M221 88V68 M46 89V71");
        g.stroke();
        g.setFill(Color.web("#194f49"));
        g.fillOval(196, 32, 12, 35);
        g.fillOval(215, 46, 12, 30);
        g.fillOval(41, 50, 10, 28);
        return c;
    }
}
