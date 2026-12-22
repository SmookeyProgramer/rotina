package br.com.rotina.desktop.telas;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.impressao.*;
import br.com.rotina.core.tempo.*;
import br.com.rotina.desktop.sqlite.Banco;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.stage.Stage;
import javafx.stage.Window;

/** Verificação explícita em ambiente gráfico. Banco exclusivo em pasta temporária. */
public final class VerificarTelas {
    private static final Path PASTA = Path.of("build", "reports", "telas");
    private static final AtomicReference<Throwable> ERRO = new AtomicReference<>();

    private VerificarTelas() { }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Ui.BR);
        Files.createDirectories(PASTA);
        Path pasta = Files.createTempDirectory("rotina-interface-");
        Path banco = pasta.resolve("teste.db");
        Path vazio = pasta.resolve("vazio.db");
        preencher(banco);
        Platform.startup(() -> Platform.setImplicitExit(false));
        try {
            verificar(vazio, true);
            try (Banco db = new Banco(vazio)) {
                db.transacao(s -> {
                    Dados salvo = new Dados(db, LocalDate.now(), Periodo.Tipo.DIA, Tela.HOJE);
                    if (salvo.blocos.size() != 1 || !salvo.blocos.get(0).concluido() ||
                            !salvo.blocos.get(0).titulo.equals("Revisão de português") ||
                            !salvo.anotacao.equals("Nota de teste")) throw new AssertionError("Persistência da agenda");
                    return null;
                });
            }
            verificar(banco, false);
        } finally {
            Platform.exit();
        }
        if (ERRO.get() != null) throw new IllegalStateException(ERRO.get());
        try (var arquivos = Files.list(pasta)) {
            for (Path arquivo : arquivos.toList()) Files.deleteIfExists(arquivo);
        }
        Files.deleteIfExists(pasta);
    }

    private static void preencher(Path arquivo) throws Exception {
        try (Banco db = new Banco(arquivo)) {
            LocalDate dia = LocalDate.now();
            db.transacao(s -> {
                s.salvarAnotacao(dia, "Levar os exercícios de revisão.");
                s.salvarOrganograma(new Organograma(new Periodo(Periodo.Tipo.DIA, dia),
                        Map.of(1L, 480, 2L, 180, 3L, 90, 4L, 60, 5L, 60)));
                s.salvarCompromisso(new Compromisso(Banco.NOVO, 3, "Almoço", 127,
                        new Compromisso.Horario(720, 60), dia.minusDays(5), null, Map.of()));
                for (int i = 0; i < 4; i++) {
                    Intervalo h = new Intervalo(dia, new int[]{450, 540, 840, 1110}[i], i == 1 ? 90 : 60);
                    s.salvarBloco(new Bloco(-1, new int[]{3, 2, 2, 5}[i], h,
                            List.of("Café da manhã", "Matemática", "Revisão de álgebra", "Praticar violão").get(i),
                            "", Bloco.Origem.MANUAL, null, true, i == 2,
                            i < 2 ? Realizado.informar(h, i == 1 ? 70 : 60) : null));
                }
                return null;
            });
        }
    }

    private static void verificar(Path arquivo, boolean vazio) throws Exception {
        Controlador app = fx(() -> {
            Thread.currentThread().setUncaughtExceptionHandler((t, ex) -> ERRO.compareAndSet(null, ex));
            Stage palco = new Stage();
            palco.setX(-3000);
            palco.setY(0);
            Controlador c = new Controlador(palco, arquivo);
            c.abrir();
            palco.setWidth(1150);
            palco.setHeight(780);
            return c;
        });
        try {
            for (Tela tela : Tela.values()) {
                Dados anterior = fx(() -> app.dados);
                if (tela != Tela.HOJE) fx(() -> {
                    if (tela == Tela.ORGANOGRAMAS) app.tipo = Periodo.Tipo.DIA;
                    app.navegar(tela);
                    return true;
                });
                aguardar(() -> app.dados != null && app.dados != anterior && app.tela == tela && !app.topo.isDisabled());
                if (tela == Tela.GERAR) {
                    fx(() -> {
                        for (var n : Ui.janela.getScene().getRoot().lookupAll(".button"))
                            if (n instanceof Button b && Ui.t("simular").equals(b.getText())) { b.fire(); return true; }
                        throw new IllegalStateException("simular");
                    });
                    aguardar(() -> !app.topo.isDisabled());
                }
                fx(() -> {
                    app.tema(false);
                    capturar(vazio ? "VAZIA" : tela.name());
                    if (tela == Tela.HOJE) {
                        app.tema(true);
                        capturar(vazio ? "VAZIA-escura" : "HOJE-escura");
                        app.tema(false);
                    }
                    return true;
                });
                if (vazio) {
                    preencherAgenda(app);
                    break;
                }
                if (tela == Tela.HOJE) {
                    fx(() -> {
                        var blocos = Ui.janela.getScene().getRoot().lookupAll(".bloco");
                        if (blocos.size() != 5 || blocos.stream().anyMatch(n -> n.getBoundsInParent().getHeight() > 100))
                            throw new AssertionError("Altura das atividades");
                        return true;
                    });
                }
                if (tela == Tela.IMPRIMIR) {
                    var modelo = fx(() -> new Checklist("»", Ui.t("anotacoes"), Ui.t("resumo"))
                            .paginar(new Rascunho(app.dia, app.dados.blocos, app.dados.categorias)));
                    Impressao.salvarPdf(PASTA.resolve("Checklist.pdf"), modelo);
                    fx(() -> {
                        Ui.janela.setWidth(980);
                        Ui.janela.setHeight(640);
                        return true;
                    });
                    aguardar(() -> Ui.janela.getScene().getWidth() < 1000);
                    fx(() -> {
                        capturar("IMPRIMIR-compacta");
                        Ui.janela.setWidth(1150);
                        Ui.janela.setHeight(780);
                        return true;
                    });
                }
            }
        } finally {
            fx(() -> { Ui.janela.hide(); app.fechar(); return true; });
        }
    }

    private static Button botao(Stage tela, String chave) {
        return tela.getScene().getRoot().lookupAll(".button").stream().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(b -> Ui.t(chave).equals(b.getText())).findFirst().orElseThrow();
    }

    private static void preencherAgenda(Controlador app) throws Exception {
        fx(() -> {
            TextArea nota = (TextArea) Ui.janela.getScene().lookup(".text-area");
            nota.setText("Nota de teste");
            Platform.runLater(() -> botao(Ui.janela, "novo").fire());
            return true;
        });
        aguardar(() -> Window.getWindows().stream().anyMatch(w -> w instanceof Stage s && Ui.t("novo").equals(s.getTitle())));
        fx(() -> {
            Stage modal = Window.getWindows().stream().filter(w -> w instanceof Stage s && Ui.t("novo").equals(s.getTitle()))
                    .map(Stage.class::cast).findFirst().orElseThrow();
            TextField titulo = modal.getScene().getRoot().lookupAll(".text-field").stream().filter(TextField.class::isInstance)
                    .map(TextField.class::cast).filter(t -> Ui.t("titulo").equals(t.getAccessibleText())).findFirst().orElseThrow();
            titulo.setText("Revisão de português");
            capturar(modal.getScene().getRoot(), "NOVO");
            botao(modal, "salvar").fire();
            return true;
        });
        aguardar(() -> app.dados.blocos.size() == 1 && !app.topo.isDisabled());
        fx(() -> {
            Button feito = (Button) Ui.janela.getScene().lookup(".check");
            feito.fire();
            return true;
        });
        aguardar(() -> app.dados.blocos.get(0).concluido() && !app.topo.isDisabled());
        fx(() -> {
            if (!"Nota de teste".equals(((TextArea) Ui.janela.getScene().lookup(".text-area")).getText()))
                throw new AssertionError("Rascunho da anotação");
            botao(Ui.janela, "salvar").fire();
            return true;
        });
        aguardar(() -> app.dados.anotacao.equals("Nota de teste") && !app.topo.isDisabled());
    }

    private static void aguardar(Callable<Boolean> pronto) throws Exception {
        for (int i = 0; i < 150; i++) {
            if (fx(pronto)) return;
            Thread.sleep(60);
        }
        throw new IllegalStateException("Tela não carregada");
    }

    private static <T> T fx(Callable<T> op) throws Exception {
        FutureTask<T> tarefa = new FutureTask<>(op);
        Platform.runLater(tarefa);
        return tarefa.get(12, TimeUnit.SECONDS);
    }

    private static void capturar(String nome) throws Exception {
        capturar(Ui.janela.getScene().getRoot(), nome);
    }

    private static void capturar(Parent raiz, String nome) throws Exception {
        raiz.applyCss();
        raiz.layout();
        WritableImage imagem = raiz.snapshot(null, null);
        int w = (int) imagem.getWidth(), h = (int) imagem.getHeight();
        int[] pixels = new int[w * h];
        imagem.getPixelReader().getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), pixels, 0, w);
        BufferedImage destino = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        destino.setRGB(0, 0, w, h, pixels, 0, w);
        ImageIO.write(destino, "png", PASTA.resolve(nome + ".png").toFile());
        System.out.println(nome + " " + w + "x" + h);
    }
}
