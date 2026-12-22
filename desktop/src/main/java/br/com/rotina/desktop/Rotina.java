package br.com.rotina.desktop;

import br.com.rotina.desktop.telas.Controlador;
import java.nio.file.Path;
import javafx.application.Application;
import javafx.stage.Stage;

public final class Rotina extends Application {
    private Controlador painel;

    @Override public void start(Stage janela) throws Exception {
        String pasta = System.getenv("LOCALAPPDATA");
        if (pasta == null) pasta = System.getProperty("user.home");
        Path banco = Path.of(System.getProperty("rotina.banco", Path.of(pasta, "Rotina", "rotina.db").toString()));
        painel = new Controlador(janela, banco);
        painel.abrir();
    }

    @Override public void stop() {
        if (painel != null) painel.fechar();
    }
}
