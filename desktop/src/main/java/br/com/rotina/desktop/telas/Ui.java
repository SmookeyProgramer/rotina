package br.com.rotina.desktop.telas;

import br.com.rotina.core.aplicacao.Agenda;
import br.com.rotina.core.dominio.Categoria;
import br.com.rotina.core.dominio.Organograma;
import br.com.rotina.core.tempo.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.*;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;
import javafx.stage.*;
import javafx.util.StringConverter;

final class Ui {
    static final Locale BR = Locale.forLanguageTag("pt-BR");
    static final ResourceBundle TEXTOS = ResourceBundle.getBundle("br.com.rotina.desktop.mensagens", BR);
    static final String CSS = Objects.requireNonNull(Ui.class.getResource("/br/com/rotina/desktop/rotina.css")).toExternalForm();
    static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/uuuu", BR);
    static Stage janela;
    static boolean escuro;

    private Ui() { }

    static String t(String chave, Object... valores) {
        String s = TEXTOS.getString(chave);
        return valores.length == 0 ? s : String.format(BR, s, valores);
    }

    static String hora(long min) { return String.format(BR, "%02d:%02d", min / 60, min % 60); }
    static String tempo(long m) {
        long n = Math.abs(m);
        return (m < 0 ? "−" : "") + (n < 60 ? n + " " + t("min") : n / 60 + "h" +
                (n % 60 == 0 ? "" : String.format(BR, "%02d", n % 60)));
    }
    static String percentual(long decimos) {
        return String.format(BR, "%s%d,%d%%", decimos < 0 ? "−" : "", Math.abs(decimos) / 10, Math.abs(decimos) % 10);
    }
    static String data(LocalDate d, String formato) { return d.format(DateTimeFormatter.ofPattern(formato, BR)); }
    static String maiuscula(String s) { return s.substring(0, 1).toUpperCase(BR) + s.substring(1); }
    static String faixa(Intervalo h) {
        int fim = h.inicio + h.duracao;
        return hora(h.inicio) + " – " + hora(fim % 1440) + (fim >= 1440 ? " +1" : "");
    }
    static String periodo(Periodo p) {
        return switch (p.tipo) {
            case DIA -> data(p.inicio, "dd MMM uuuu");
            case SEMANA -> data(p.inicio, "dd MMM") + " – " + data(p.fim().minusDays(1), "dd MMM uuuu");
            case MES -> maiuscula(data(p.inicio, "MMMM 'de' uuuu"));
        };
    }
    static int minuto(String s) {
        String[] partes = s.trim().split(":", -1);
        if (partes.length != 2 || !s.trim().matches("[0-9]{1,2}:[0-9]{2}"))
            throw new IllegalArgumentException("HORA_INVALIDA");
        int h = Integer.parseInt(partes[0]), m = Integer.parseInt(partes[1]);
        if (h > 23 || m > 59) throw new IllegalArgumentException("HORA_INVALIDA");
        return h * 60 + m;
    }
    static int numero(String s) {
        if (!s.trim().matches("[0-9]{1,7}")) throw new IllegalArgumentException("NUMERO_INVALIDO");
        return Integer.parseInt(s.trim());
    }
    static LocalDate lerData(DatePicker campo) {
        String entrada = campo.getEditor().getText().trim();
        if (entrada.isBlank() && campo.getValue() != null && campo.getScene() == null) return campo.getValue();
        LocalDate dia = LocalDate.parse(entrada, DATA.withResolverStyle(java.time.format.ResolverStyle.STRICT));
        if (dia.getYear() < 2 || dia.getYear() > 9998) throw new IllegalArgumentException("DATA_INVALIDA");
        return dia;
    }

    static <N extends Node> N estilo(N n, String... estilos) {
        n.getStyleClass().addAll(estilos);
        return n;
    }
    static Label rot(String texto, String... estilos) {
        Label l = estilo(new Label(texto), estilos);
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }
    // Ao medir o gráfico de um botão, o JavaFX pode oferecer largura zero.
    static Label rotLinha(String texto, String... estilos) {
        Label l = estilo(new Label(texto), estilos);
        l.setMinWidth(0);
        return l;
    }
    static <N extends Region> N expandir(N n) {
        HBox.setHgrow(n, Priority.ALWAYS);
        n.setMaxWidth(Double.MAX_VALUE);
        return n;
    }
    static Region espaco() { return expandir(new Region()); }
    static HBox linha(double gap, Node... nos) {
        HBox h = new HBox(gap, nos);
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }
    static VBox coluna(double gap, Node... nos) { return new VBox(gap, nos); }
    static VBox painel(Node... nos) { return estilo(coluna(14, nos), "painel"); }
    static ScrollPane rolar(Node n) {
        ScrollPane s = new ScrollPane(n);
        s.setFitToWidth(true);
        s.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(s, Priority.ALWAYS);
        return s;
    }
    static Button botao(String nome, Runnable acao, String... estilos) {
        Button b = estilo(new Button(nome), estilos);
        b.setOnAction(e -> proteger(acao));
        b.setMinWidth(Region.USE_PREF_SIZE);
        return b;
    }
    static Button principal(String texto, Runnable acao) { return botao(texto, acao, "principal"); }
    static Button icone(String id, String nome, Runnable acao) {
        Button b = botao("", acao, "icone");
        b.setGraphic(desenho(id));
        b.setAccessibleText(nome);
        b.setTooltip(new Tooltip(nome));
        return b;
    }
    static SVGPath desenho(String id) {
        SVGPath p = estilo(new SVGPath(), "traco");
        p.setContent(switch (id) {
            case "HOJE" -> "M3 5H21V21H3Z M7 3V7 M17 3V7 M3 10H21 M8 15L11 18L16 13";
            case "SEMANA" -> "M3 4H21V20H3Z M3 9H21 M9 9V20 M15 9V20";
            case "MES" -> "M3 4H21V20H3Z M3 9H21 M3 14H21 M9 9V20 M15 9V20 M7 2V6 M17 2V6";
            case "CATEGORIAS" -> "M3 3H12L22 13L13 22L3 12Z M8 8L8.1 8";
            case "ORGANOGRAMAS" -> "M10 3A9 9 0 1 0 21 14H10Z M14 2V10H22A9 9 0 0 0 14 2Z";
            case "FIXOS" -> "M12 3A9 9 0 1 0 12.01 3Z M12 7V12L16 15";
            case "GERAR" -> "M10 4Q11 12 19 13Q11 14 10 22Q9 14 1 13Q9 12 10 4Z M19 1V7 M16 4H22";
            case "IMPRIMIR" -> "M6 8V3H18V8 M6 17H2V8H22V17H18 M6 13H18V21H6Z M18 11H19";
            case "AJUSTES" -> "M2 6H8 M12 6H22 M2 17H13 M17 17H22 M10 4A2 2 0 1 0 10.01 4 M15 15A2 2 0 1 0 15.01 15";
            case "ant" -> "M15 5L8 12L15 19";
            case "prox" -> "M9 5L16 12L9 19";
            case "mais" -> "M4 12H20 M12 4V20";
            case "menu" -> "M4 12H4.2 M12 12H12.2 M20 12H20.2";
            case "feito" -> "M4 12L10 18L21 5";
            case "trava" -> "M5 10H19V21H5Z M8 10V6A4 4 0 0 1 16 6V10";
            case "editar" -> "M4 16L16 4L20 8L8 20L3 21Z M13 7L17 11";
            default -> throw new IllegalArgumentException(id);
        });
        p.setFill(null);
        p.setStrokeLineCap(StrokeLineCap.ROUND);
        p.setStrokeLineJoin(StrokeLineJoin.ROUND);
        return p;
    }
    static Circle ponto(Categoria c) { return new Circle(5, Color.web(c.cor)); }

    static VBox campo(String nome, Control valor) {
        Label l = rot(nome, "campo");
        l.setLabelFor(valor);
        valor.setAccessibleText(nome);
        valor.setMaxWidth(Double.MAX_VALUE);
        return expandir(coluna(5, l, valor));
    }
    static TextField entrada(String valor) {
        TextField campo = new TextField(valor);
        campo.setPrefColumnCount(8);
        return campo;
    }
    static DatePicker dataCampo(LocalDate dia) {
        DatePicker d = new DatePicker(dia);
        d.setConverter(new StringConverter<>() {
            @Override public String toString(LocalDate valor) { return valor == null ? "" : DATA.format(valor); }
            @Override public LocalDate fromString(String texto) {
                if (texto.isBlank()) return null;
                return LocalDate.parse(texto, DATA.withResolverStyle(java.time.format.ResolverStyle.STRICT));
            }
        });
        d.setPromptText(t("formatoData"));
        if (dia != null) d.getEditor().setText(DATA.format(dia));
        return d;
    }

    static CheckBox diaInteiro(TextField de, TextField ate, boolean selecionado) {
        CheckBox campo = new CheckBox(t("inteiro"));
        campo.selectedProperty().addListener((o, anterior, marcado) -> {
            if (marcado) ate.textProperty().bind(de.textProperty());
            else ate.textProperty().unbind();
            ate.setDisable(marcado);
        });
        campo.setSelected(selecionado);
        return campo;
    }
    static <T> ComboBox<T> escolha(Collection<T> opcoes, T inicial, Function<T, String> legenda) {
        ComboBox<T> c = new ComboBox<>();
        c.getItems().addAll(opcoes);
        c.setConverter(new StringConverter<>() {
            @Override public String toString(T item) { return item == null ? "" : legenda.apply(item); }
            @Override public T fromString(String s) {
                return opcoes.stream().filter(i -> legenda.apply(i).equals(s)).findFirst().orElse(null);
            }
        });
        c.setValue(inicial);
        return c;
    }

    static void proteger(Runnable acao) {
        try { acao.run(); } catch (RuntimeException e) { erro(e); }
    }

    static void erro(Throwable erro) {
        String codigo = erro.getMessage();
        String mensagem;
        if (erro instanceof Agenda.Conflito c) mensagem = t("colisao", c.titulo, DATA.format(c.dia));
        else if (erro instanceof Organograma.Excesso ex) mensagem = t("excesso", tempo(ex.minutos));
        else if (erro instanceof java.time.zone.ZoneRulesException) mensagem = t("FUSO_INVALIDO");
        else if (erro instanceof DateTimeException) mensagem = t("DATA_INVALIDA");
        else if (codigo != null && TEXTOS.containsKey(codigo)) mensagem = t(codigo);
        else {
            mensagem = t("falha");
            erro.printStackTrace();
        }
        alerta(Alert.AlertType.ERROR, t("erro"), mensagem);
    }

    static boolean confirmar(String mensagem) {
        return alerta(Alert.AlertType.CONFIRMATION, t("confirmar"), mensagem);
    }

    static boolean alerta(Alert.AlertType tipo, String titulo, String mensagem) {
        Alert alerta = new Alert(tipo);
        alerta.initOwner(Formulario.dono());
        alerta.setTitle(t("app"));
        alerta.setHeaderText(titulo);
        alerta.setContentText(mensagem);
        DialogPane p = alerta.getDialogPane();
        p.getStylesheets().add(CSS);
        if (escuro) estilo(p, "escuro");
        if (tipo == Alert.AlertType.CONFIRMATION) {
            ((Button) p.lookupButton(ButtonType.OK)).setText(t("confirmar"));
            ((Button) p.lookupButton(ButtonType.CANCEL)).setText(t("cancelar"));
        }
        return alerta.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    static final class Formulario {
        private static Formulario aberto;
        private boolean aguardando;
        final Stage palco = new Stage();
        final VBox campos = coluna(13);
        final HBox acoes = linha(8);
        final Button ok;
        Formulario(String titulo, double largura, String confirmar, Runnable gravar) {
            palco.initOwner(dono());
            palco.initModality(Modality.WINDOW_MODAL);
            palco.setTitle(titulo);
            ok = principal(confirmar, () -> {
                if (gravar != null) gravar.run();
                if (!aguardando) palco.close();
            });
            ok.setDefaultButton(true);
            Button cancelar = botao(t("cancelar"), palco::close);
            cancelar.setCancelButton(true);
            acoes.getChildren().addAll(espaco(), cancelar, ok);
            ScrollPane rolagem = rolar(campos);
            rolagem.setMaxHeight(Screen.getPrimary().getVisualBounds().getHeight() - 235);
            campos.setPadding(new Insets(2, 12, 3, 2));
            VBox raiz = estilo(coluna(16, rot(titulo, "titulo2"), rolagem, acoes), "formulario");
            raiz.setPrefWidth(largura);
            if (escuro) estilo(raiz, "escuro");
            Scene cena = new Scene(raiz);
            cena.getStylesheets().add(CSS);
            palco.setScene(cena);
            palco.setResizable(true);
            palco.setOnCloseRequest(e -> { if (aguardando) e.consume(); });
        }
        static Stage dono() { return aberto != null && aberto.palco.isShowing() ? aberto.palco : janela; }

        // Se a gravação falhar, o usuário pode corrigir os campos sem digitá-los novamente.
        static Formulario aguardarBanco() {
            if (aberto == null || !aberto.palco.isShowing()) return null;
            aberto.aguardando = true;
            aberto.palco.getScene().getRoot().setDisable(true);
            return aberto;
        }
        void concluir(boolean sucesso) {
            aguardando = false;
            palco.getScene().getRoot().setDisable(false);
            if (sucesso) palco.close();
        }
        void exibir(Node... nos) {
            campos.getChildren().addAll(nos);
            Formulario anterior = aberto;
            aberto = this;
            try { palco.showAndWait(); } finally { aberto = anterior; }
        }
    }
}
