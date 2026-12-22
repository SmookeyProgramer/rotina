package br.com.rotina.core.portas;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Gerador;
import br.com.rotina.core.tempo.*;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;

/**
 * Cada transação usa uma conexão do adaptador. Uma exceção desfaz todas as mudanças.
 * A revisão muda a cada gravação relevante, inclusive entre instâncias do aplicativo.
 */
public interface Repositorio {
    <T> T transacao(Function<Sessao, T> operacao);

    interface Sessao {
        long revisao();
        Gerador.Entrada carregar(Periodo periodo, Gerador.Modo modo);
        List<Categoria> categorias();
        void salvarCategoria(Categoria categoria);
        void excluirCategoriaSemVinculos(long categoria);
        void reatribuirVinculos(long origem, long destino);
        void salvarOrganograma(Organograma plano);
        void salvarCompromisso(Compromisso compromisso);
        void salvarConfiguracao(Configuracao configuracao);
        void salvarAnotacao(LocalDate dia, String texto);
        String anotacao(LocalDate dia);
        void excluirBloco(long id);
        void salvarBloco(Bloco bloco);
        void substituirFaixas(LocalDate dia, List<Intervalo> faixas);
    }
}
