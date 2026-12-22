package br.com.rotina.desktop.telas;

import br.com.rotina.core.aplicacao.*;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.*;
import br.com.rotina.desktop.sqlite.Banco;
import java.time.*;
import java.util.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import static br.com.rotina.desktop.telas.Ui.*;
import java.time.format.TextStyle;

final class Fixos {
    private final Controlador app;
    private final Dados d;

    Fixos(Controlador app) { this.app = app; d = app.dados; }

    VBox construir() {
        app.cabecalho(t("FIXOS"), t("fixosDica"),
                principal(t("novoFixo"), () -> editar(null)));
        VBox lista = painel();
        LocalDate hoje = LocalDate.now();
        for (Compromisso c : d.series) {
            boolean passado = c.ate != null && c.ate.isBefore(hoje);
            StringJoiner dias = new StringJoiner(" · ");
            for (DayOfWeek dia : DayOfWeek.values()) if ((c.mascara & (1 << (dia.getValue() - 1))) != 0)
                dias.add(dia.getDisplayName(TextStyle.SHORT, BR));
            Categoria cat = d.categorias.get(c.categoria);
            VBox texto = coluna(6, rot(c.titulo + " · " + cat.nome, "forte"),
                    rot(faixa(new Intervalo(c.desde, c.padrao.inicio, c.padrao.duracao)) + "   " + dias, "muted"),
                    rot(DATA.format(c.desde) + " – " + (c.ate == null ? t("semFim") : DATA.format(c.ate)) +
                            "   ·   " + t("excecoes", c.excecoes.size()), "pequeno"));
            HBox linha = estilo(linha(12, ponto(cat), expandir(texto)), "item");
            if (passado) linha.getChildren().add(rot(t("encerrado"), "badge"));
            else linha.getChildren().addAll(botao(t("editar"), () -> editar(c)),
                    botao(c.desde.isBefore(hoje) ? t("encerrar") : t("excluir"), () -> {
                        if (confirmar(t("encerrarDica")))
                            app.gravar(db -> db.encerrar(c, hoje));
                    }, "perigo"));
            lista.getChildren().add(linha);
        }
        if (d.series.isEmpty()) lista.getChildren().addAll(rot(t("vazioFixo"), "titulo2"),
                rot(t("exemploFixo"), "muted"));
        return coluna(0, rolar(lista));
    }

    private void editar(Compromisso c) {
        LocalDate hoje = LocalDate.now();
        boolean separar = c != null && c.desde.isBefore(hoje);
        TextField titulo = entrada(c == null ? "" : c.titulo);
        ComboBox<Categoria> categoria = app.categorias(c == null ? null : c.categoria);
        TextField inicio = entrada(c == null ? "08:00" : hora(c.padrao.inicio));
        TextField fim = entrada(c == null ? "09:00" : hora((c.padrao.inicio + c.padrao.duracao) % 1440));
        CheckBox inteiro = diaInteiro(inicio, fim, c != null && c.padrao.duracao == 1440);
        DatePicker desde = dataCampo(c == null ? app.dia : separar ? hoje : c.desde);
        DatePicker ate = dataCampo(c == null ? null : c.ate);
        CheckBox[] dias = new CheckBox[7];
        HBox semana = linha(10);
        for (int i = 0; i < 7; i++) {
            dias[i] = new CheckBox(DayOfWeek.of(i + 1).getDisplayName(TextStyle.SHORT, BR));
            dias[i].setSelected(c == null ? i < 5 : (c.mascara & (1 << i)) != 0);
            semana.getChildren().add(dias[i]);
        }
        Map<LocalDate, Compromisso.Horario> mapa = new TreeMap<>();
        if (c != null) c.excecoes.forEach((dia, h) -> { if (!separar || !dia.isBefore(hoje)) mapa.put(dia, h); });
        VBox excecoes = coluna(6);
        listar(mapa, excecoes);
        Button adicionar = botao(t("adicionarExcecao"), () -> {
            DatePicker data = dataCampo(app.dia);
            CheckBox cancela = new CheckBox(t("cancelarNeste"));
            cancela.setSelected(true);
            TextField a = entrada(inicio.getText()), b = entrada(fim.getText());
            a.disableProperty().bind(cancela.selectedProperty());
            b.disableProperty().bind(cancela.selectedProperty());
            new Formulario(t("adicionarExcecao"), 450, t("aplicar"), () -> {
                LocalDate dia = lerData(data);
                Compromisso.Horario h = null;
                if (!cancela.isSelected()) {
                    Intervalo horario = Intervalo.entre(dia, minuto(a.getText()), minuto(b.getText()), false);
                    Agenda.validarPasso(horario, d.config.passo);
                    h = new Compromisso.Horario(horario.inicio, horario.duracao);
                }
                mapa.put(dia, h);
                listar(mapa, excecoes);
            }).exibir(campo(t("data"), data), cancela, linha(12, campo(t("inicio"), a), campo(t("fim"), b)));
        });
        new Formulario(c == null ? t("novoFixo") : t("editarFixo"), 635, t("salvar"), () -> {
            int mascara = 0;
            for (int i = 0; i < dias.length; i++) if (dias[i].isSelected()) mascara |= 1 << i;
            LocalDate data = lerData(desde);
            if (separar && data.isBefore(hoje)) throw new IllegalArgumentException("DATA_ANTERIOR");
            Intervalo h = Intervalo.entre(data, minuto(inicio.getText()), minuto(fim.getText()), inteiro.isSelected());
            if (c == null || c.padrao.inicio != h.inicio || c.padrao.duracao != h.duracao) Agenda.validarPasso(h, d.config.passo);
            Compromisso novo = new Compromisso(c == null || separar ? Banco.NOVO : c.id, categoria.getValue().id,
                    titulo.getText(), mascara, new Compromisso.Horario(h.inicio, h.duracao), data,
                    ate.getEditor().getText().isBlank() ? null : lerData(ate), mapa);
            if (c != null && !confirmar(t("revisarSerie"))) return;
            app.gravar(db -> {
                if (separar) db.encerrar(c, hoje);
                db.salvarCompromisso(novo);
            });
        }).exibir(linha(10, campo(t("titulo"), titulo), campo(t("categoria"), categoria)), semana,
                linha(12, campo(t("inicio"), inicio), campo(t("fim"), fim), inteiro),
                linha(12, campo(t("desde"), desde), campo(t("ate"), ate)),
                rot(separar ? t("separar") : t("passoDica", d.config.passo), "muted"),
                adicionar, excecoes);
    }

    private void listar(Map<LocalDate, Compromisso.Horario> mapa, VBox lista) {
        lista.getChildren().clear();
        mapa.forEach((dia, h) -> lista.getChildren().add(linha(8, rot(DATA.format(dia)),
                rot(h == null ? t("cancelado") : faixa(new Intervalo(dia, h.inicio, h.duracao))),
                espaco(), botao(t("remover"), () -> {
                    mapa.remove(dia);
                    listar(mapa, lista);
                }, "link"))));
    }
}
