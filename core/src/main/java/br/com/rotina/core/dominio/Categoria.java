package br.com.rotina.core.dominio;

import java.text.Normalizer;
import java.util.Locale;

public final class Categoria {
    public final long id;
    public final String nome, cor;
    public final boolean arquivada;
    public final Integer inicioJanela, fimJanela, minimo, maximo;

    public Categoria(long id, String nome, String cor, boolean arquivada, Integer inicioJanela,
                     Integer fimJanela, Integer minimo, Integer maximo) {
        this.nome = Normalizer.normalize(nome.trim(), Normalizer.Form.NFC);
        if (id <= 0 || this.nome.isEmpty() || !cor.matches("#[a-fA-F0-9]{6}"))
            throw new IllegalArgumentException("CATEGORIA_INVALIDA");
        if ((inicioJanela == null) != (fimJanela == null) ||
                (inicioJanela != null && (inicioJanela < 0 || inicioJanela >= 1440 ||
                        fimJanela < 0 || fimJanela >= 1440 || inicioJanela.equals(fimJanela))))
            throw new IllegalArgumentException("JANELA_INVALIDA");
        int menor = minimo == null ? 1 : minimo;
        int maior = maximo == null ? 1440 : maximo;
        if (menor < 1 || maior > 1440 || menor > maior)
            throw new IllegalArgumentException("LIMITES_INVALIDOS");
        this.id = id;
        this.cor = cor.toUpperCase(Locale.ROOT);
        this.arquivada = arquivada;
        this.inicioJanela = inicioJanela;
        this.fimJanela = fimJanela;
        this.minimo = minimo;
        this.maximo = maximo;
    }

    public boolean preferido(int minuto) {
        if (inicioJanela == null) return true;
        return inicioJanela < fimJanela ? minuto >= inicioJanela && minuto < fimJanela
                : minuto >= inicioJanela || minuto < fimJanela;
    }

    public Categoria arquivar() {
        return new Categoria(id, nome, cor, true, inicioJanela, fimJanela, minimo, maximo);
    }
}
