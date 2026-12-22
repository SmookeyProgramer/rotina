package br.com.rotina.core.aplicacao;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Gerador;
import br.com.rotina.core.portas.Repositorio;
import br.com.rotina.core.tempo.Periodo;
import java.util.Collections;
import java.util.Objects;

/** Captura curta, cálculo sem transação e escrita otimista pelo executor da plataforma. */
public final class Planejamento {
    private final Repositorio repositorio;

    public Planejamento(Repositorio repositorio) {
        this.repositorio = Objects.requireNonNull(repositorio);
    }

    private static final class Leitura {
        final long revisao;
        final Gerador.Entrada entrada;
        Leitura(long revisao, Gerador.Entrada entrada) {
            this.revisao = revisao;
            this.entrada = entrada;
        }
    }

    public final class Proposta {
        private final long revisao;
        public final Gerador.Resultado resultado;
        private Proposta(Leitura dados) {
            revisao = dados.revisao;
            resultado = Gerador.simular(dados.entrada);
        }

        public boolean requerConfirmacao() {
            return resultado.entrada.modo == Gerador.Modo.DO_ZERO || !resultado.remover.isEmpty();
        }

        public void aplicar(boolean confirmado) {
            if (!resultado.aplicavel) throw new IllegalStateException("PROPOSTA_BLOQUEADA");
            if (requerConfirmacao() && !confirmado) throw new IllegalStateException("CONFIRMACAO_NECESSARIA");
            repositorio.transacao(s -> {
                if (s.revisao() != revisao) throw new IllegalStateException("PROPOSTA_DESATUALIZADA");
                for (Bloco b : resultado.remover) s.excluirBloco(b.id);
                if (resultado.entrada.modo == Gerador.Modo.DO_ZERO) {
                    Periodo p = resultado.entrada.periodo;
                    for (int i = 0; i < p.dias; i++)
                        s.substituirFaixas(p.inicio.plusDays(i), Collections.emptyList());
                }
                for (Bloco b : resultado.blocos) if (b.id < 0) s.salvarBloco(b);
                return null;
            });
        }
    }

    public Proposta simular(Periodo periodo, Gerador.Modo modo) {
        Leitura dados = repositorio.transacao(s -> new Leitura(s.revisao(), s.carregar(periodo, modo)));
        return new Proposta(dados);
    }
}
