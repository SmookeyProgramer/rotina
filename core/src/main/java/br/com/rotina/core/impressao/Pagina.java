package br.com.rotina.core.impressao;

import java.util.*;

/** Coordenadas em milésimos de milímetro, origem superior esquerda. */
public final class Pagina {
    public static final int LARGURA = 210000, ALTURA = 297000;
    public enum Tipo { TEXTO, LINHA, CAIXA }

    public static final class Elemento {
        public final Tipo tipo;
        public final int x, y, largura, altura, decimosPt;
        public final String texto;

        Elemento(Tipo tipo, int x, int y, int largura, int altura, int decimosPt, String texto) {
            this.tipo = tipo;
            this.x = x;
            this.y = y;
            this.largura = largura;
            this.altura = altura;
            this.decimosPt = decimosPt;
            this.texto = texto;
        }
    }

    public final List<Elemento> elementos;
    Pagina(List<Elemento> elementos) {
        this.elementos = Collections.unmodifiableList(new ArrayList<>(elementos));
    }
}
