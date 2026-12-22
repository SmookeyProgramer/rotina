package br.com.rotina.desktop.telas;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.*;
import br.com.rotina.desktop.sqlite.Banco;
import java.time.*;
import java.util.*;
import java.util.function.*;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.*;
import static br.com.rotina.desktop.telas.Ui.*;
import static br.com.rotina.desktop.telas.Tela.*;
import javafx.application.Platform;
import javafx.fxml.*;
import javafx.scene.input.*;
import javafx.scene.text.Font;
import java.util.concurrent.*;
import java.io.IOException;

/** A janela é dona da conexão, que só o executor acessa. */
public final class Controlador {
    @FXML private BorderPane raiz;
    @FXML private VBox navegacao, area;
    @FXML VBox topo;
    @FXML private StackPane corpo;
    @FXML private HBox aviso;
    @FXML private Label mensagem;
    @FXML private Button desfazer, ajustes;
    private final java.nio.file.Path arquivo;
    private final Stage palco;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> new Thread(r, "rotina-local"));
    private Banco banco;
    private boolean encerrado;
    private int pedido;
    private final Map<Tela, Button> botoes = new EnumMap<>(Tela.class);
    Dados dados;
    String notaPendente;
    LocalDate dia = LocalDate.now();
    Tela tela = HOJE;
    Periodo.Tipo tipo = Periodo.Tipo.DIA;
    BooleanSupplier podeSair = () -> true;

    public Controlador(Stage palco, java.nio.file.Path arquivo) {
        this.palco = palco;
        this.arquivo = arquivo;
    }

    public void abrir() throws IOException {
        Ui.janela = palco;
        for (String fonte : List.of("Sans-Regular", "Sans-Bold", "Mono-Regular"))
            Font.loadFont(getClass().getResource("/br/com/rotina/desktop/fontes/Liberation" + fonte + ".ttf").toExternalForm(), 14);
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/br/com/rotina/desktop/principal.fxml"), TEXTOS);
        loader.setController(this);
        loader.load();
        Rectangle2D telaUtil = Screen.getPrimary().getVisualBounds();
        Scene cena = new Scene(raiz, Math.min(1220, telaUtil.getWidth() - 32), Math.min(820, telaUtil.getHeight() - 58));
        cena.getStylesheets().add(CSS);
        palco.setTitle(t("app"));
        palco.setScene(cena);
        palco.setMinWidth(Math.min(980, telaUtil.getWidth()));
        palco.setMinHeight(Math.min(600, telaUtil.getHeight()));
        cena.widthProperty().addListener((o, antes, agora) -> compactar(cena));
        cena.heightProperty().addListener((o, antes, agora) -> compactar(cena));
        compactar(cena);
        palco.setOnCloseRequest(e -> { if (!podeSair.getAsBoolean()) e.consume(); });
        for (Tela item : Tela.values()) {
            if (item == HOJE || item == CATEGORIAS)
                navegacao.getChildren().add(rot(item == HOJE ? t("agenda") : t("planejamento"), "grupo"));
            Button b = item == AJUSTES ? ajustes : botao(t(item.name()), () -> navegar(item), "nav");
            if (item == AJUSTES) b.setOnAction(e -> navegar(AJUSTES));
            else navegacao.getChildren().add(b);
            StackPane icone = new StackPane(desenho(item.name()));
            icone.setMinWidth(25);
            b.setGraphic(icone);
            b.setMaxWidth(Double.MAX_VALUE);
            botoes.put(item, b);
        }
        atalho(cena, KeyCode.N, () -> {
            if (tela == HOJE || podeSair.getAsBoolean()) new Blocos(this).formulario(null, false);
        });
        atalho(cena, KeyCode.P, () -> navegar(IMPRIMIR));
        atalho(cena, KeyCode.T, () -> navegar(HOJE));
        atalho(cena, KeyCode.G, () -> navegar(GERAR));
        palco.show();
        executar(() -> {
            banco = new Banco(arquivo);
            return temaEscuro();
        }, tema -> {
            tema(tema);
            carregar();
            palco.focusedProperty().addListener((obs, anterior, foco) -> {
                if (foco && !encerrado) executar(Controlador::temaEscuro, this::tema);
            });
        });
    }

    private void compactar(Scene cena) {
        raiz.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("compacta"),
                cena.getWidth() < 1100 || cena.getHeight() < 645);
    }

    private void atalho(Scene cena, KeyCode tecla, Runnable acao) {
        cena.getAccelerators().put(new KeyCodeCombination(tecla, KeyCombination.SHORTCUT_DOWN),
                () -> { if (dados != null && !area.isDisabled()) proteger(acao); });
    }

    private static boolean temaEscuro() {
        if (!System.getProperty("os.name").startsWith("Windows")) return false;
        try {
            Process processo = new ProcessBuilder("reg.exe", "query",
                    "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                    "/v", "AppsUseLightTheme").redirectErrorStream(true).start();
            if (!processo.waitFor(2, TimeUnit.SECONDS)) {
                processo.destroy();
                return false;
            }
            try (var entrada = processo.getInputStream()) {
                return new String(entrada.readAllBytes(), java.nio.charset.StandardCharsets.US_ASCII).trim().endsWith("0x0");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (IOException ex) {
            return false;
        }
        return false;
    }

    void tema(boolean escuro) {
        Ui.escuro = escuro;
        if (escuro && !raiz.getStyleClass().contains("escuro")) estilo(raiz, "escuro");
        if (!escuro) raiz.getStyleClass().remove("escuro");
    }

    public void fechar() {
        if (encerrado) return;
        encerrado = true;
        executor.submit(() -> { if (banco != null) banco.close(); return null; });
        executor.shutdown();
    }

    private <T> void executar(Callable<T> tarefa, Consumer<T> sucesso) {
        executar(tarefa, sucesso, null);
    }

    private <T> void executar(Callable<T> tarefa, Consumer<T> sucesso, Formulario formulario) {
        executor.submit(() -> {
            try {
                T resultado = tarefa.call();
                Platform.runLater(() -> { if (!encerrado) proteger(() -> sucesso.accept(resultado)); });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    if (encerrado) return;
                    if (formulario != null) formulario.concluir(false);
                    area.setDisable(false);
                    erro(e);
                    if (banco == null) palco.close();
                });
            }
        });
    }

    <T> void consultar(Function<Banco,T> funcao, Consumer<T> sucesso) {
        int agora = pedido;
        Formulario formulario = Formulario.aguardarBanco();
        area.setDisable(true);
        executar(() -> funcao.apply(banco), valor -> {
            if (formulario != null) formulario.concluir(true);
            area.setDisable(false);
            if (agora == pedido) sucesso.accept(valor);
        }, formulario);
    }

    void gravar(Consumer<Banco> acao) { gravar(acao, null); }

    void gravar(Consumer<Banco> acao, Consumer<Banco> inversa) {
        long revisao = dados.revisao;
        consultar(db -> db.transacao(s -> {
            db.conferir(revisao);
            acao.accept(db);
            return db.revisao();
        }), nova -> {
            podeSair = () -> true;
            carregar();
            notificar(t("salvo"), inversa == null ? null : () -> {
                if (dados.revisao != nova) throw new IllegalStateException("PROPOSTA_DESATUALIZADA");
                gravar(inversa);
            });
        });
    }

    void notificar(String texto, Runnable inversa) {
        mensagem.setText(texto);
        aviso.setManaged(true);
        aviso.setVisible(true);
        desfazer.setVisible(inversa != null);
        desfazer.setManaged(inversa != null);
        desfazer.setOnAction(e -> proteger(inversa));
    }

    @FXML private void ocultarAviso() { aviso.setVisible(false); aviso.setManaged(false); }

    void navegar(Tela alvo) { ir(alvo, alvo == HOJE ? LocalDate.now() : dia); }

    void ir(Tela alvo, LocalDate data) {
        if (dados == null || area.isDisabled() || !podeSair.getAsBoolean()) return;
        notaPendente = null;
        dia = data;
        tela = alvo;
        if (alvo == SEMANA) tipo = Periodo.Tipo.SEMANA;
        if (alvo == MES) tipo = Periodo.Tipo.MES;
        if (alvo == HOJE || alvo == IMPRIMIR) tipo = Periodo.Tipo.DIA;
        carregar();
    }

    void carregar() {
        ocultarAviso();
        podeSair = () -> true;
        pedido++;
        LocalDate data = dia;
        Periodo.Tipo periodo = tipo;
        Tela destino = tela;
        consultar(db -> db.transacao(s -> new Dados(db, data, periodo, destino)), valor -> {
            dados = valor;
            if (dados.anotacao.equals(notaPendente)) notaPendente = null;
            mostrar();
        });
    }

    void mostrar() {
        botoes.forEach((item, b) -> {
            b.getStyleClass().remove("atual");
            if (tela == item) estilo(b, "atual");
        });
        topo.getChildren().clear();
        VBox pagina = switch (tela) {
            case HOJE, SEMANA, MES -> new Calendario(this).construir();
            case CATEGORIAS, AJUSTES -> new Cadastros(this).construir();
            case FIXOS -> new Fixos(this).construir();
            case ORGANOGRAMAS, GERAR -> new Orcamento(this).construir();
            case IMPRIMIR -> new Impressao(this).construir();
        };
        pagina.setMinHeight(0);
        corpo.getChildren().setAll(pagina);
    }

    void cabecalho(String titulo, String detalhe, Node... acoes) {
        VBox texto = coluna(4, rot(titulo, "titulo"));
        if (!detalhe.isBlank()) texto.getChildren().add(rot(detalhe, "muted"));
        HBox linha = linha(10, expandir(texto));
        linha.getChildren().addAll(acoes);
        topo.getChildren().add(linha);
    }

    HBox periodoEscolha(boolean tipos) {
        HBox opcoes = linha(7);
        if (tipos) {
            for (Periodo.Tipo op : Periodo.Tipo.values()) {
                Button b = botao(t(op.name()), () -> {
                    if (op != tipo && podeSair.getAsBoolean()) { tipo = op; carregar(); }
                }, tipo == op ? "selecionado" : "leve");
                opcoes.getChildren().add(b);
            }
            opcoes.getChildren().add(espaco());
        }
        DatePicker seletor = dataCampo(dia);
        seletor.setPrefWidth(147);
        seletor.setAccessibleText(t("data"));
        seletor.setOnAction(e -> proteger(() -> {
            if (seletor.getValue() != null && !seletor.getValue().equals(dia)) ir(tela, seletor.getValue());
        }));
        opcoes.getChildren().addAll(icone("ant", t("anterior"), () -> avancar(-1)), seletor,
                icone("prox", t("proximo"), () -> avancar(1)), botao(t("HOJE"), () -> ir(tela, LocalDate.now())));
        return opcoes;
    }

    private void avancar(int d) {
        ir(tela, tipo == Periodo.Tipo.MES ? dia.plusMonths(d) :
                tipo == Periodo.Tipo.SEMANA ? dia.plusWeeks(d) : dia.plusDays(d));
    }

    ComboBox<Categoria> categorias(Long id) {
        List<Categoria> lista = dados.categorias.values().stream().filter(c -> !c.arquivada || Objects.equals(c.id, id)).toList();
        if (lista.isEmpty()) throw new IllegalStateException("SEM_CATEGORIA");
        return escolha(lista, id == null ? lista.get(0) : dados.categorias.get(id), c -> c.nome);
    }
}
