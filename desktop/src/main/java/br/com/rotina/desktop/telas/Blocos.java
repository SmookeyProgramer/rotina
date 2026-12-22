package br.com.rotina.desktop.telas;

import br.com.rotina.core.aplicacao.*;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import static br.com.rotina.desktop.telas.Ui.*;
import static br.com.rotina.desktop.telas.Tela.*;
import javafx.scene.input.MouseEvent;

final class Blocos {
    private final Controlador app;
    Blocos(Controlador app) { this.app = app; }

    void formulario(Bloco b, boolean duplicar) {
        if (b != null && !duplicar && b.origem == Bloco.Origem.FIXO) {
            app.navegar(FIXOS);
            return;
        }
        int passo = app.dados.config.passo;
        int base = 9 * 60;
        for (Bloco item : app.dados.blocos) {
            if (item.horario.dia.equals(app.dia) && item.horario.inicio < base + 60)
                base = Math.max(base, item.horario.inicio + item.horario.duracao);
        }
        int inicio = b == null ? ((base + passo - 1) / passo * passo) % 1440 :
                (b.horario.inicio + (duplicar ? b.horario.duracao : 0)) % 1440;
        String nome = duplicar ? t("duplicar") : b == null ? t("novo") : t("editarBloco");
        TextField titulo = entrada(b == null ? "" : b.titulo);
        titulo.setPromptText(t("tituloOpcional"));
        TextArea descricao = new TextArea(b == null ? "" : b.descricao);
        descricao.setWrapText(true);
        descricao.setPrefRowCount(3);
        ComboBox<Categoria> categoria = app.categorias(b == null ? null : b.categoria);
        DatePicker data = dataCampo(b == null ? app.dia : duplicar ? b.horario.fim().toLocalDate() : b.horario.dia);
        TextField de = entrada(hora(inicio));
        TextField ate = entrada(hora((inicio + (b == null ? 60 : b.horario.duracao)) % 1440));
        CheckBox inteiro = diaInteiro(de, ate, b != null && b.horario.duracao == 1440);
        CheckBox trava = new CheckBox(t("fixar"));
        trava.setSelected(b != null && !duplicar && b.travado);
        Formulario form = new Formulario(nome, 540, t("salvar"), () -> {
            Intervalo h = Intervalo.entre(lerData(data), minuto(de.getText()), minuto(ate.getText()), inteiro.isSelected());
            if (b == null || duplicar || !h.equals(b.horario)) Agenda.validarPasso(h, passo);
            boolean novo = b == null || duplicar;
            Bloco valor = new Bloco(novo ? -1 : b.id, categoria.getValue().id, h, titulo.getText().trim(),
                    descricao.getText(), novo ? Bloco.Origem.MANUAL : b.origem, null, true, trava.isSelected(),
                    novo ? null : b.realizado);
            if (!novo && b.concluido() && !confirmar(t("alterarConcluido"))) return;
            app.gravar(db -> db.editar(valor), novo ? null : db -> db.editar(b));
        });
        form.exibir(campo(t("titulo"), titulo), campo(t("categoria"), categoria),
                linha(10, campo(t("data"), data), campo(t("inicio"), de), campo(t("fim"), ate)),
                rot(t("passoDica", passo), "muted"), inteiro, campo(t("descricao"), descricao), trava);
    }

    void menu(Bloco b, Node ancora) {
        ContextMenu menu = new ContextMenu();
        if (b.origem != Bloco.Origem.FIXO) {
            opcao(menu, t("editarBloco"), () -> formulario(b, false));
            opcao(menu, b.travado ? t("destravar") : t("travar"), () ->
                    app.gravar(db -> db.salvarBloco(b.travar(!b.travado)), db -> db.salvarBloco(b)));
            if (!b.concluido()) opcao(menu, t("dividir"), () -> dividir(b));
        } else opcao(menu, t("FIXOS"), () -> app.navegar(FIXOS));
        opcao(menu, t("duplicar"), () -> formulario(b, true));
        opcao(menu, t("registrar"), () -> realizado(b));
        if (b.concluido()) opcao(menu, t("reabrir"), () -> alternar(b));
        else if (b.origem != Bloco.Origem.FIXO) opcao(menu, t("remover"), () -> {
            if (confirmar(t("reservar")))
                app.gravar(db -> db.remover(b), db -> db.editar(new Bloco(-1, b.categoria, b.horario,
                        b.titulo, b.descricao, b.origem, null, b.editado, b.travado, null)));
        });
        menu.show(ancora, Side.BOTTOM, 0, 0);
    }

    private void opcao(ContextMenu m, String texto, Runnable acao) {
        MenuItem item = new MenuItem(texto);
        item.setOnAction(e -> proteger(acao));
        m.getItems().add(item);
    }

    void alternar(Bloco b) {
        if (b.concluido() && !confirmar(t("confirmarReabrir"))) return;
        Bloco outro = b.concluido() ? new Bloco(b.id, b.categoria, b.horario, b.titulo, b.descricao,
                b.origem, b.compromisso, b.editado, b.travado, null) :
                b.concluir(Realizado.informar(b.horario, b.horario.duracao));
        app.gravar(db -> db.salvarBloco(outro), b.id > 0 ? db -> db.salvarBloco(b) : null);
    }

    private void dividir(Bloco b) {
        int passo = app.dados.config.passo;
        if (b.horario.duracao < passo * 2) throw new IllegalArgumentException("CORTE_INVALIDO");
        TextField parte = entrada(Integer.toString(b.horario.duracao / (passo * 2) * passo));
        new Formulario(t("dividir"), 420, t("confirmar"), () -> {
            int minutos = numero(parte.getText());
            if (minutos % passo != 0) throw new IllegalArgumentException("PASSO_INVALIDO");
            List<Bloco> partes = Edicao.dividir(b, minutos, -1);
            app.gravar(db -> partes.forEach(db::editar));
        }).exibir(rot(app.dados.nome(b) + " · " + faixa(b.horario), "muted"), campo(t("primeira"), parte));
    }

    private static ZonedDateTime instante(DatePicker dia, TextField hora, ZoneId zona, ComboBox<String> escolha) {
        LocalDateTime local = lerData(dia).atStartOfDay().plusMinutes(minuto(hora.getText()));
        List<ZoneOffset> offsets = zona.getRules().getValidOffsets(local);
        int indice = escolha.getSelectionModel().getSelectedIndex();
        return Realizado.resolver(local, zona, offsets.size() == 2 && indice > 0 ? offsets.get(indice - 1) : null);
    }

    void realizado(Bloco b) {
        List<Realizado.Parcela> parcelas = b.concluido() ? b.realizado.parcelas : List.of();
        boolean temHora = !parcelas.isEmpty() && parcelas.get(0).inicio != null;
        int total = b.concluido() ? parcelas.stream().mapToInt(p -> p.minutos).sum() : b.horario.duracao;
        TextField minutos = entrada(Integer.toString(total));
        CheckBox usar = new CheckBox(t("usarHoras"));
        LocalDateTime a = temHora ? parcelas.get(0).inicio.toLocalDateTime() :
                b.horario.dia.atStartOfDay().plusMinutes(b.horario.inicio);
        LocalDateTime z = temHora ? parcelas.get(parcelas.size() - 1).fim.toLocalDateTime() : b.horario.fim();
        DatePicker d1 = dataCampo(a.toLocalDate()), d2 = dataCampo(z.toLocalDate());
        TextField h1 = entrada(dataHora(a)), h2 = entrada(dataHora(z));
        String fuso = temHora ? parcelas.get(0).fuso.getId() : ZoneId.systemDefault().getId();
        TextField zona1 = entrada(fuso), zona2 = entrada(fuso);
        List<String> opcoes = List.of(t("automatico"), t("primeiro"), t("segundo"));
        ComboBox<String> op1 = escolha(opcoes, opcoes.get(0), s -> s);
        ComboBox<String> op2 = escolha(opcoes, opcoes.get(0), s -> s);
        VBox limites = coluna(10, linha(8, campo(t("inicio"), d1), campo(t("hora"), h1), campo(t("fuso"), zona1)),
                linha(8, campo(t("fim"), d2), campo(t("hora"), h2), campo(t("fuso"), zona2)),
                linha(8, campo(t("repetidoInicio"), op1), campo(t("repetidoFim"), op2)));
        limites.disableProperty().bind(usar.selectedProperty().not());
        minutos.disableProperty().bind(usar.selectedProperty());
        usar.setSelected(temHora);
        new Formulario(t("registrar"), 580, t("salvar"), () -> {
            Realizado r = usar.isSelected() ? Realizado.entre(instante(d1, h1, ZoneId.of(zona1.getText()), op1),
                    instante(d2, h2, ZoneId.of(zona2.getText()), op2), null)
                    : Realizado.informar(b.horario, numero(minutos.getText()));
            if (b.concluido() && !confirmar(t("substituirReal"))) return;
            app.gravar(db -> db.salvarBloco(b.concluir(r)), b.id > 0 ? db -> db.salvarBloco(b) : null);
        }).exibir(rot(app.dados.nome(b) + " · " + faixa(b.horario), "muted"), campo(t("minutosFeitos"), minutos), usar, limites);
    }

    private static String dataHora(LocalDateTime data) {
        return data.format(DateTimeFormatter.ofPattern("HH:mm"));
    }

    void arrastavel(Node alvo, Bloco b, Label horario) {
        if (b.origem == Bloco.Origem.FIXO) return;
        double[] origem = {0};
        int[] passos = {0};
        int passo = app.dados.config.passo;
        alvo.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> { origem[0] = e.getScreenY(); passos[0] = 0; });
        alvo.addEventFilter(MouseEvent.MOUSE_DRAGGED, e -> {
            passos[0] = (int) ((e.getScreenY() - origem[0]) / 12);
            horario.setText(faixa(mover(b.horario, passos[0] * passo)));
            if (passos[0] != 0) e.consume();
        });
        alvo.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            if (passos[0] == 0) return;
            e.consume();
            if (alvo instanceof Button botao) botao.disarm();
            horario.setText(faixa(b.horario));
            Intervalo h = mover(b.horario, passos[0] * passo);
            if (confirmar(t("confirmarMover", DATA.format(h.dia), faixa(h))))
                app.gravar(db -> db.editar(b.editar(h, b.titulo, b.descricao)), db -> db.editar(b));
        });
    }

    private static Intervalo mover(Intervalo h, int minutos) {
        int inicio = h.inicio + minutos;
        return new Intervalo(h.dia.plusDays(Math.floorDiv(inicio, 1440)), Math.floorMod(inicio, 1440), h.duracao);
    }
}
