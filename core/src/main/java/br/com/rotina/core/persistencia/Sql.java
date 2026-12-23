package br.com.rotina.core.persistencia;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Recursos compartilhados pelos dois adaptadores. Um gatilho é um único comando. */
public final class Sql {
    public static final int VERSAO = 3;
    private Sql() { }

    private static String recurso(String nome) {
        String caminho = "/br/com/rotina/core/sql/" + nome + ".sql";
        InputStream entrada = Sql.class.getResourceAsStream(caminho);
        if (entrada == null) throw new IllegalStateException(caminho);
        try (BufferedReader leitor = new BufferedReader(new InputStreamReader(entrada, StandardCharsets.UTF_8))) {
            StringBuilder texto = new StringBuilder();
            String linha;
            while ((linha = leitor.readLine()) != null) texto.append(linha).append('\n');
            return texto.toString();
        } catch (IOException falha) {
            throw new UncheckedIOException(falha);
        }
    }

    public static List<String> migracoes(int atual, int destino) {
        if (atual < 0 || destino < atual || destino > VERSAO)
            throw new IllegalArgumentException("VERSAO_INCOMPATIVEL");
        List<String> comandos = new ArrayList<>();
        for (int n = atual + 1; n <= destino; n++) {
            String sql = recurso(String.format(Locale.ROOT, "migracoes/V%03d", n));
            int inicio = sql.indexOf("-- INICIO DO CORPO");
            int fim = sql.indexOf("-- FIM DO CORPO");
            if (inicio < 0 || fim <= inicio) throw new IllegalStateException("MIGRACAO_INVALIDA");
            String[] partes = sql.substring(inicio, fim).split("(?m)^-- @comando\\n");
            if (partes.length < 2) throw new IllegalStateException("MIGRACAO_VAZIA");
            for (int i = 1; i < partes.length; i++) comandos.add(partes[i].trim());
        }
        return Collections.unmodifiableList(comandos);
    }

    public enum Consulta {
        CATEGORIAS, ORGANOGRAMAS, FIXOS, EXCECOES, BLOCOS, REALIZADO, FAIXAS, ANOTACOES, VINCULOS,
        CONFIGURACAO, PLANOS_CATEGORIA, FORA_PERIODO, BLOCOS_SERIE, INTERVALOS;
        public final String sql = recurso("consultas/" + name().toLowerCase(Locale.ROOT));
    }

    public enum Gravacao {
        CONFIGURAR, CRIAR_CATEGORIA, EDITAR_CATEGORIA, EXCLUIR_CATEGORIA, REATRIBUIR_FIXOS,
        REATRIBUIR_BLOCOS, CRIAR_ORGANOGRAMA, LIMPAR_COTAS, INCLUIR_COTA, EXCLUIR_ORGANOGRAMA,
        CRIAR_FIXO, EDITAR_FIXO, ENCERRAR_FIXO, EXCLUIR_FIXO, LIMPAR_EXCECOES, INCLUIR_EXCECAO,
        CRIAR_BLOCO, EDITAR_BLOCO, EXCLUIR_BLOCO, LIMPAR_PARCELAS, INCLUIR_PARCELA,
        LIMPAR_FAIXAS, INCLUIR_FAIXA, EXCLUIR_ANOTACAO, INCLUIR_ANOTACAO;

        private static final Map<Gravacao, String> COMANDOS = carregar();

        private static Map<Gravacao, String> carregar() {
            Map<Gravacao, String> mapa = new EnumMap<>(Gravacao.class);
            for (String parte : recurso("gravacoes").split("(?m)^-- @")) {
                if (parte.isEmpty()) continue;
                int fim = parte.indexOf('\n');
                Gravacao chave = valueOf(parte.substring(0, fim));
                if (mapa.put(chave, parte.substring(fim).trim()) != null)
                    throw new IllegalStateException("SQL_DUPLICADO");
            }
            if (mapa.size() != values().length) throw new IllegalStateException("SQL_AUSENTE");
            return mapa;
        }

        public String sql() { return COMANDOS.get(this); }
    }
}
