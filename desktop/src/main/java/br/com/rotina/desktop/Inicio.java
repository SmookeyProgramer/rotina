package br.com.rotina.desktop;

import javafx.application.Application;
import java.util.Locale;

public final class Inicio {
    private Inicio() { }

    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));
        Application.launch(Rotina.class, args);
    }
}
