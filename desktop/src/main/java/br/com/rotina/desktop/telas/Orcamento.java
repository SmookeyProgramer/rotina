package br.com.rotina.desktop.telas;

import br.com.rotina.core.aplicacao.*;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.*;
import br.com.rotina.core.tempo.*;
import java.time.*;
import java.util.*;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import static br.com.rotina.desktop.telas.Ui.*;
import static br.com.rotina.desktop.telas.Tela.*;
import javafx.scene.canvas.*;

final class Orcamento {
    private final Controlador app;
    private final Dados d;
    private final Map<Long, TextField> campos = new LinkedHashMap<>();
    private final Map<Long, Label> percentuais = new HashMap<>(), saldos = new HashMap<>();
    private final Label livre = rot("", "titulo2");
    private final Canvas grafico = new Canvas(580, 14);
    private Button salvar;
    private boolean sujo;

    Orcamento(Controlador app) { this.app = app; d = app.dados; }

    VBox construir() {
        boolean editor = app.tela == ORGANOGRAMAS;
        app.cabecalho(t(app.tela.name()), periodo(d.periodo), editor ?
                botao(t("GERAR"), () -> app.navegar(GERAR)) : botao(t("ORGANOGRAMAS"), () -> app.navegar(ORGANOGRAMAS)));
        app.topo.getChildren().add(app.periodoEscolha(true));
        return editor ? editar() : gerar();
    }

    private VBox editar() {
        VBox lista = coluna(10);
        salvar = principal(t("salvar"), this::salvar);
        Button copiar = botao(t("copiarDe"), this::copiar);
        HBox acoes = linha(10, copiar, espaco());
        if (d.plano != null) acoes.getChildren().add(botao(t("excluir"), () -> {
            if (confirmar(t("excluirPlano")))
                app.gravar(db -> db.excluirPlano(d.periodo), db -> db.salvarOrganograma(d.plano));
        }, "perigo"));
        acoes.getChildren().add(salvar);
        HBox barra = linha(14, expandir(livre), rot(t("capacidade", tempo(d.periodo.minutos())), "muted"));
        VBox cabeca = painel(barra, grafico);
        grafico.widthProperty().bind(cabeca.widthProperty().subtract(46));
        grafico.widthProperty().addListener((o, a, b) -> recalcular());
        lista.getChildren().add(linhaCota(rot(t("categoria"), "campo"), rot(t("cota"), "campo"),
                rot(t("percentual"), "campo"), rot(t("usado"), "campo"), rot(t("saldo"), "campo")));
        for (Categoria c : d.categorias.values()) {
            if (c.arquivada && !d.comparacao.containsKey(c.id)) continue;
            int min = d.plano == null ? 0 : d.plano.cotas.getOrDefault(c.id, 0);
            TextField campo = entrada(Integer.toString(min));
            campo.setAccessibleText(c.nome + " · " + t("cota"));
            campos.put(c.id, campo);
            Label percentual = rot(""), saldo = rot("");
            percentuais.put(c.id, percentual);
            saldos.put(c.id, saldo);
            campo.textProperty().addListener((o, a, b) -> { sujo = true; recalcular(); });
            lista.getChildren().add(linhaCota(linha(8, ponto(c), rot(c.nome + (c.arquivada ? " · " + t("arquivada") : ""), "forte")),
                    campo, percentual, rot(tempo(usado(c.id))), saldo));
        }
        lista.getChildren().add(rot(t("cotaDica"), "pequeno"));
        lista.setPadding(new Insets(5, 18, 8, 8));
        app.podeSair = () -> !sujo || confirmar(t("descartar"));
        recalcular();
        return coluna(14, cabeca, rolar(lista), acoes);
    }

    private HBox linhaCota(Region nome, Region campo, Region percentual, Region usado, Region saldo) {
        campo.setPrefWidth(102);
        percentual.setPrefWidth(146);
        usado.setPrefWidth(92);
        saldo.setPrefWidth(96);
        return linha(13, expandir(nome), campo, percentual, usado, saldo);
    }
    private long usado(long id) {
        Comparacao v = d.comparacao.get(id);
        return v == null ? 0 : v.realizado;
    }

    private int valor(long id) {
        String texto = campos.get(id).getText();
        return texto.isBlank() ? 0 : numero(texto);
    }

    private void recalcular() {
        int limite = d.periodo.minutos();
        long total = 0;
        double w = grafico.getWidth();
        GraphicsContext g = grafico.getGraphicsContext2D();
        g.clearRect(0, 0, w, 14);
        g.setFill(Color.web(escuro ? "#405256" : "#dde7e3"));
        g.fillRoundRect(0, 0, w, 14, 6, 6);
        try {
            for (long id : campos.keySet()) {
                int min = valor(id);
                percentuais.get(id).setText(tempo(min) + " · " + percentual((1000L * min + limite / 2) / limite));
                saldos.get(id).setText(tempo(min - usado(id)));
                g.setFill(Color.web(d.categorias.get(id).cor));
                g.fillRect(w * total / limite, 0, w * min / limite, 14);
                total += min;
            }
            livre.setText(total > limite ? t("excesso", tempo(total - limite)) : t("livreCotas", tempo(limite - total)));
            salvar.setDisable(total > limite);
        } catch (IllegalArgumentException e) {
            livre.setText(t("NUMERO_INVALIDO"));
            salvar.setDisable(true);
        }
        livre.getStyleClass().remove("alerta");
        if (salvar.isDisabled()) estilo(livre, "alerta");
    }

    private void salvar() {
        Map<Long, Integer> valores = new TreeMap<>();
        for (long id : campos.keySet()) if (valor(id) > 0) valores.put(id, valor(id));
        Organograma novo = new Organograma(d.periodo, valores);
        if (d.plano != null && !confirmar(t("trocarCota"))) return;
        app.gravar(db -> db.salvarOrganograma(novo), d.plano == null ?
                db -> db.excluirPlano(d.periodo) : db -> db.salvarOrganograma(d.plano));
    }

    private void copiar() {
        DatePicker data = dataCampo(d.periodo.inicio.minusDays(1));
        new Formulario(t("copiarDe"), 420, t("copiar"), () -> {
            Periodo origem = Periodo.contendo(d.periodo.tipo, lerData(data), d.config.primeiroDia);
            if (sujo && !confirmar(t("descartar"))) return;
            app.consultar(db -> db.plano(origem), plano -> {
                if (plano == null) throw new IllegalStateException("SEM_FONTE");
                campos.forEach((id, campo) -> campo.setText(plano.cotas.getOrDefault(id, 0).toString()));
                app.notificar(t("copiado"), null);
            });
        }).exibir(campo(t("data"), data));
    }

    private VBox gerar() {
        ToggleGroup grupo = new ToggleGroup();
        RadioButton manter = new RadioButton(t("regenerar"));
        RadioButton zero = new RadioButton(t("zero"));
        manter.setToggleGroup(grupo);
        zero.setToggleGroup(grupo);
        manter.setSelected(true);
        VBox relatorio = coluna(12);
        Button simular = principal(t("simular"), () -> {
            Gerador.Modo modo = zero.isSelected() ? Gerador.Modo.DO_ZERO : Gerador.Modo.REGENERAR;
            app.consultar(db -> new Planejamento(db).simular(d.periodo, modo), p -> relatorio(p, relatorio));
        });
        grupo.selectedToggleProperty().addListener((o, a, b) -> relatorio.getChildren().clear());
        VBox escolha = painel(linha(18, manter, zero, espaco(), simular),
                rot(t("modoDica"), "muted"));
        return coluna(15, escolha, rolar(relatorio));
    }

    private void relatorio(Planejamento.Proposta proposta, VBox area) {
        Gerador.Resultado r = proposta.resultado;
        area.getChildren().clear();
        VBox caixa = painel(rot(t("relatorio"), "titulo2"));
        area.getChildren().add(caixa);
        if (r.orcamento != null) {
            String fontes = String.join(" + ", r.orcamento.fontes.stream().map(p -> t(p.tipo.name()) + " " + periodo(p)).toList());
            caixa.getChildren().add(rot(t(r.orcamento.convertida() ? "conversao" : "origem", fontes), "forte"));
            if (r.orcamento.convertida()) caixa.getChildren().add(rot(t("arredondado", d.config.passo), "muted"));
            for (long id : r.orcamento.divergentes)
                caixa.getChildren().add(rot(t("divergencia", d.categorias.get(id).nome), "alerta"));
        }
        for (Gerador.Aviso a : r.avisos) {
            String motivo = t("motivo." + a.motivo);
            if (a.categoria != 0) motivo = d.categorias.get(a.categoria).nome + " · " + motivo;
            if (a.minutos > 0) motivo += " · " + tempo(a.minutos);
            if (a.primeiro != null) motivo += " · " + d.nome(a.primeiro) + " " +
                    DATA.format(a.primeiro.horario.dia) + " " + faixa(a.primeiro.horario);
            if (a.segundo != null) motivo += " × " + d.nome(a.segundo) + " " + faixa(a.segundo.horario);
            caixa.getChildren().add(rot(motivo, "alerta"));
        }
        if (!r.aplicavel) {
            caixa.getChildren().add(botao(r.orcamento == null ? t("ORGANOGRAMAS") : t("FIXOS"),
                    () -> app.navegar(r.orcamento == null ? ORGANOGRAMAS : FIXOS)));
            return;
        }
        caixa.getChildren().add(rot(t("saldoAgenda", tempo(r.semBlocos), tempo(r.disponivelNaGrade)), "muted"));
        Map<Long, Comparacao> totais = Comparacao.porCategoria(d.periodo, r.blocos, r.orcamento.plano);
        totais.forEach((id, v) -> caixa.getChildren().add(linha(8, ponto(d.categorias.get(id)),
                expandir(rot(d.categorias.get(id).nome, "forte")), rot(t("relatoCota", tempo(v.cota), tempo(v.planejado),
                        tempo(r.faltas.getOrDefault(id, 0)))))));
        caixa.getChildren().add(rot(t("mudancas", r.blocos.size(), r.remover.size(),
                r.entrada.modo == Gerador.Modo.DO_ZERO ? r.entrada.reservas.size() : 0)));
        caixa.getChildren().add(principal(t("aplicarProposta"), () -> {
            if (proposta.requerConfirmacao() && !confirmar(t("confirmarGeracao", r.remover.size()))) return;
            app.consultar(db -> { proposta.aplicar(true); return true; }, ok -> {
                app.ir(switch (d.periodo.tipo) { case DIA -> HOJE; case SEMANA -> SEMANA; case MES -> MES; }, app.dia);
                app.notificar(t("gerado"), null);
            });
        }));
        ListView<Bloco> previa = new ListView<>();
        previa.setPrefHeight(230);
        previa.setPlaceholder(rot(t("semBlocos")));
        previa.getItems().setAll(r.blocos);
        previa.setCellFactory(v -> new ListCell<>() {
            @Override protected void updateItem(Bloco b, boolean vazio) {
                super.updateItem(b, vazio);
                setText(vazio || b == null ? null : data(b.horario.dia, "dd/MM") + "    " + faixa(b.horario) + "     " + d.nome(b));
            }
        });
        caixa.getChildren().add(previa);
    }
}
