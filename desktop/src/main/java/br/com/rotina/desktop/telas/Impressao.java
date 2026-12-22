package br.com.rotina.desktop.telas;

import br.com.rotina.core.aplicacao.*;
import br.com.rotina.core.impressao.*;
import java.util.*;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;
import javafx.stage.*;
import static br.com.rotina.desktop.telas.Ui.*;
import javafx.print.*;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import java.io.*;
import java.nio.file.Files;

final class Impressao {
    private final Controlador app;
    private final Dados d;
    private final Rascunho rascunho;
    private final Checklist layout = new Checklist("»", t("anotacoes"), t("resumo"));
    private final ListView<Rascunho.Item> lista = new ListView<>();
    private final StackPane folha = estilo(new StackPane(), "prancheta");
    private final Label indicador = rot("");
    private final Button pdf, imprimir, aplicar;
    private List<Pagina> paginas = List.of();
    private int pagina;
    private boolean mudou;
    private double zoom = 0.64;

    Impressao(Controlador app) {
        this.app = app;
        d = app.dados;
        rascunho = new Rascunho(app.dia, d.blocos, d.categorias);
        pdf = principal(t("salvarPdf"), this::exportar);
        imprimir = botao(t("imprimir"), this::imprimir);
        aplicar = botao(t("aplicarProposta"), this::aplicar);
    }

    VBox construir() {
        app.cabecalho(t("revisao"), periodo(d.periodo), app.periodoEscolha(false), imprimir, pdf);
        lista.setPlaceholder(rot(t("semBlocos")));
        lista.setAccessibleText(t("programacao"));
        lista.setCellFactory(v -> new ListCell<>() {
            @Override protected void updateItem(Rascunho.Item i, boolean vazio) {
                super.updateItem(i, vazio);
                setText(vazio || i == null ? null : hora(i.inicio) + " – " + hora(i.fim) + "    " + i.categoria + "\n" + i.tarefa);
            }
        });
        lista.setOnMouseClicked(e -> { if (e.getClickCount() == 2) proteger(this::editar); });
        VBox.setVgrow(lista, Priority.ALWAYS);
        HBox botoes = linha(6, botao(t("editar"), this::editar), botao("↑", () -> mover(-1)), botao("↓", () -> mover(1)),
                botao(t("remover"), () -> {
                    int i = indice();
                    if (confirmar(t("removerRascunho"))) {
                        rascunho.remover(i);
                        atualizar(i, true);
                    }
                }, "perigo"));
        botoes.getChildren().get(1).setAccessibleText(t("subir"));
        botoes.getChildren().get(2).setAccessibleText(t("descer"));
        String resumo = d.plano == null ? t("semOrcamento") :
                t("totalPlano", tempo(1440 - d.plano.livre), tempo(d.plano.livre));
        VBox esquerda = painel(rot(t("rascunho"), "titulo2"), rot(t("somente"), "muted"),
                lista, botoes, rot(resumo, "pequeno"), aplicar);
        esquerda.setPrefWidth(355);
        esquerda.setMinWidth(320);
        ScrollPane visual = new ScrollPane(folha);
        visual.setFitToHeight(true);
        visual.setFitToWidth(true);
        visual.setPannable(true);
        VBox.setVgrow(visual, Priority.ALWAYS);
        VBox direita = coluna(10, linha(7, icone("ant", t("anterior"), () -> mudar(-1)), indicador,
                icone("prox", t("proximo"), () -> mudar(1)), espaco(),
                botao("−", () -> { zoom = Math.max(0.35, zoom - 0.1); desenhar(); }),
                botao("+", () -> { zoom = Math.min(2, zoom + 0.1); desenhar(); })), visual);
        direita.setMinWidth(260);
        HBox linha = linha(16, esquerda, expandir(direita));
        linha.setAlignment(Pos.TOP_LEFT);
        VBox.setVgrow(linha, Priority.ALWAYS);
        app.podeSair = () -> !mudou || confirmar(t("descartar"));
        atualizar(0, false);
        return coluna(0, linha);
    }

    private void atualizar(int i, boolean editado) {
        mudou |= editado;
        lista.getItems().setAll(rascunho.itens());
        if (!lista.getItems().isEmpty()) lista.getSelectionModel().select(Math.min(i, lista.getItems().size() - 1));
        aplicar.setDisable(!mudou);
        try {
            paginas = layout.paginar(rascunho);
            mudar(0);
            pdf.setDisable(false);
            imprimir.setDisable(false);
        } catch (IllegalArgumentException ex) {
            paginas = List.of();
            indicador.setText("—");
            folha.getChildren().setAll(rot(t("FORA_WINANSI"), "alerta"));
            pdf.setDisable(true);
            imprimir.setDisable(true);
        }
    }

    private int indice() {
        int i = lista.getSelectionModel().getSelectedIndex();
        if (i < 0) throw new IllegalArgumentException("ESCOLHER_ITEM");
        return i;
    }

    private void mover(int sentido) {
        int i = indice(), outro = i + sentido;
        if (outro >= 0 && outro < lista.getItems().size()) {
            rascunho.mover(i, outro);
            atualizar(outro, true);
        }
    }

    private void editar() {
        int i = indice();
        Rascunho.Item item = rascunho.itens().get(i);
        TextField titulo = entrada(item.tarefa), a = entrada(hora(item.inicio)), b = entrada(hora(item.fim));
        TextField categoria = entrada(item.categoria);
        new Formulario(t("editarRascunho"), 470, t("aplicar"), () -> {
            String nome = Checklist.validar(categoria.getText().trim());
            if (nome.isEmpty()) throw new IllegalArgumentException("CATEGORIA_INVALIDA");
            rascunho.editar(i, nome, Checklist.validar(titulo.getText()), minuto(a.getText()),
                    b.getText().equals("24:00") ? 1440 : minuto(b.getText()));
            atualizar(i, true);
        }).exibir(campo(t("titulo"), titulo), campo(t("nomeImpresso"), categoria),
                linha(10, campo(t("inicio"), a), campo(t("fim"), b)));
    }

    private void aplicar() {
        Agenda.Alteracoes mudancas = new Agenda.Alteracoes(rascunho, d.blocos, d.config.passo);
        if (confirmar(t("confirmarRascunho", mudancas.editar.size(), mudancas.remover.size()))) {
            app.gravar(db -> {
                mudancas.remover.forEach(db::remover);
                mudancas.editar.forEach(db::editar);
            });
        }
    }

    private void mudar(int delta) {
        pagina = Math.max(0, Math.min(paginas.size() - 1, pagina + delta));
        desenhar();
    }

    private void desenhar() {
        if (paginas.isEmpty()) return;
        indicador.setText(t("pagina", pagina + 1, paginas.size()));
        folha.getChildren().setAll(renderizar(paginas.get(pagina), zoom, 0, 0));
    }

    private static double pt(int um) { return um * 72.0 / 25400; }

    static Pane renderizar(Pagina modelo, double escala, double esquerda, double topo) {
        Pane p = new Pane();
        p.setStyle("-fx-background-color: white;");
        double w = pt(Pagina.LARGURA) * escala, h = pt(Pagina.ALTURA) * escala;
        p.setMinSize(w, h);
        p.setMaxSize(w, h);
        p.setPrefSize(w, h);
        for (Pagina.Elemento e : modelo.elementos) {
            double x = pt(e.x) * escala - esquerda, y = pt(e.y) * escala - topo;
            Node elemento;
            if (e.tipo == Pagina.Tipo.TEXTO) {
                Text texto = new Text(x, y, e.texto);
                texto.setFont(Font.font("Liberation Mono", e.decimosPt * escala / 10));
                texto.setFill(Color.BLACK);
                elemento = texto;
            } else {
                Shape forma = e.tipo == Pagina.Tipo.CAIXA ?
                        new Rectangle(x, y, pt(e.largura) * escala, pt(e.altura) * escala) :
                        new Line(x, y, x + pt(e.largura) * escala, y + pt(e.altura) * escala);
                forma.setFill(Color.TRANSPARENT);
                forma.setStroke(Color.BLACK);
                forma.setStrokeWidth(0.5 * escala);
                elemento = forma;
            }
            p.getChildren().add(elemento);
        }
        return p;
    }

    private void exportar() {
        FileChooser seletor = new FileChooser();
        seletor.setTitle(t("salvarPdf"));
        seletor.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF", "*.pdf"));
        seletor.setInitialFileName("Rotina-" + app.dia + ".pdf");
        File destino = seletor.showSaveDialog(janela);
        if (destino == null) return;
        if (!destino.getName().toLowerCase(Locale.ROOT).endsWith(".pdf")) destino = new File(destino + ".pdf");
        if (destino.exists() && !confirmar(t("trocarPdf"))) return;
        java.nio.file.Path alvo = destino.toPath();
        List<Pagina> copia = paginas;
        app.consultar(db -> {
            salvarPdf(alvo, copia);
            return alvo;
        }, caminho -> app.notificar(t("pdfSalvo", caminho), null));
    }

    static void salvarPdf(java.nio.file.Path alvo, List<Pagina> paginas) {
        try {
            java.nio.file.Path temp = Files.createTempFile(alvo.toAbsolutePath().getParent(), "rotina-", ".tmp");
            try {
                try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(temp))) { Pdf.escrever(paginas, out); }
                Files.move(temp, alvo, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temp); }
        } catch (IOException erro) { throw new IllegalStateException("PDF_ERRO", erro); }
    }

    private void imprimir() {
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) throw new IllegalStateException("SEM_IMPRESSORA");
        job.getJobSettings().setPageLayout(job.getPrinter().createPageLayout(Paper.A4, PageOrientation.PORTRAIT,
                Printer.MarginType.HARDWARE_MINIMUM));
        if (!job.showPrintDialog(janela)) { job.cancelJob(); return; }
        PageLayout pagina = job.getJobSettings().getPageLayout();
        double margem = pt(15000);
        if (!Paper.A4.equals(pagina.getPaper()) || pagina.getPageOrientation() != PageOrientation.PORTRAIT ||
                Math.max(Math.max(pagina.getLeftMargin(), pagina.getRightMargin()),
                        Math.max(pagina.getTopMargin(), pagina.getBottomMargin())) > margem) {
            job.cancelJob();
            throw new IllegalStateException("PAPEL_INVALIDO");
        }
        PageRange[] intervalos = job.getJobSettings().getPageRanges();
        for (int i = 0; i < paginas.size(); i++) {
            int n = i + 1;
            if (intervalos != null && Arrays.stream(intervalos).noneMatch(r -> r.getStartPage() <= n && n <= r.getEndPage())) continue;
            Pane folha = renderizar(paginas.get(i), 1, pagina.getLeftMargin(), pagina.getTopMargin());
            if (!job.printPage(pagina, folha)) {
                job.cancelJob();
                throw new IllegalStateException("IMPRESSAO_ERRO");
            }
        }
        if (!job.endJob()) throw new IllegalStateException("IMPRESSAO_ERRO");
    }
}
