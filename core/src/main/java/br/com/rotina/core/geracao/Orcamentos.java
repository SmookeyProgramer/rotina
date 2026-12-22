package br.com.rotina.core.geracao;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.Periodo;
import java.time.LocalDate;
import java.util.*;
import static br.com.rotina.core.tempo.Periodo.Tipo;

public final class Orcamentos {
    private Orcamentos() { }

    public static final class Escolha {
        public final Organograma plano;
        public final List<Periodo> fontes;
        public final Set<Long> divergentes;
        public final long residuoNumerador, denominador;

        private Escolha(Organograma plano, Fracoes base, Set<Long> divergentes) {
            this.plano = plano;
            fontes = Collections.unmodifiableList(new ArrayList<>(base.fontes));
            this.divergentes = Collections.unmodifiableSet(divergentes);
            long soma = 0;
            for (long n : base.numeradores.values()) soma += n;
            denominador = base.denominador;
            residuoNumerador = soma - (plano.periodo.minutos() - plano.livre) * denominador;
        }
        public boolean convertida() { return !fontes.get(0).equals(plano.periodo); }
    }

    // O MMC de 7, 28, 29, 30 e 31 evita erro acumulado nas conversões.
    private static final class Fracoes {
        final long denominador = 377580L;
        final Map<Long, Long> numeradores = new TreeMap<>();
        final Set<Periodo> fontes = new LinkedHashSet<>();

        void somar(Organograma origem, int fator, int divisor) {
            fontes.add(origem.periodo);
            origem.cotas.forEach((id, min) ->
                    numeradores.merge(id, min * (denominador / divisor) * fator, Long::sum));
        }

        Organograma distribuir(Periodo destino, int passo) {
            Map<Long, Integer> cotas = new TreeMap<>();
            long unidade = denominador * passo;
            long resto = 0;
            for (Map.Entry<Long, Long> item : numeradores.entrySet()) {
                cotas.put(item.getKey(), (int) (item.getValue() / unidade) * passo);
                resto += item.getValue() % unidade;
            }
            List<Long> ids = new ArrayList<>(cotas.keySet());
            ids.sort(Comparator.comparingLong((Long id) -> -(numeradores.get(id) % unidade))
                    .thenComparingLong(Long::longValue));
            for (int i = 0; i < resto / unidade; i++) cotas.merge(ids.get(i), passo, Integer::sum);
            return new Organograma(destino, cotas);
        }
    }

    public static Optional<Escolha> resolver(Periodo destino, Configuracao config, Collection<Organograma> planos) {
        Map<Periodo, Organograma> indice = new HashMap<>();
        for (Organograma o : planos)
            if (indice.put(o.periodo, o) != null) throw new IllegalArgumentException("PERIODO_DUPLICADO");
        List<Fracoes> opcoes = new ArrayList<>();
        Organograma direto = indice.get(destino);
        if (direto != null) {
            Fracoes propria = new Fracoes();
            propria.somar(direto, 1, 1);
            opcoes.add(propria);
        }
        // A ordem natural DIA, SEMANA, MES, retirando o próprio tipo, é a prioridade aprovada.
        for (Tipo tipo : Tipo.values()) {
            if (tipo == destino.tipo) continue;
            Fracoes f = new Fracoes();
            if (tipo == Tipo.MES && destino.tipo == Tipo.SEMANA) {
                for (int i = 0; i < 7; i++) {
                    LocalDate dia = destino.inicio.plusDays(i);
                    Organograma o = indice.get(Periodo.contendo(tipo, dia, config.primeiroDia));
                    if (o == null) { f = null; break; }
                    f.somar(o, 1, o.periodo.dias);
                }
            } else {
                Organograma o = indice.get(Periodo.contendo(tipo, destino.inicio, config.primeiroDia));
                if (o == null) continue;
                f.somar(o, destino.dias, o.periodo.dias);
            }
            if (f != null) opcoes.add(f);
        }
        if (opcoes.isEmpty()) return Optional.empty();
        Fracoes base = opcoes.get(0);
        Set<Long> diferem = new TreeSet<>();
        for (Fracoes outra : opcoes) {
            Set<Long> ids = new TreeSet<>(base.numeradores.keySet());
            ids.addAll(outra.numeradores.keySet());
            for (long id : ids) if (!base.numeradores.getOrDefault(id, 0L)
                    .equals(outra.numeradores.getOrDefault(id, 0L))) diferem.add(id);
        }
        return Optional.of(new Escolha(direto != null ? direto : base.distribuir(destino, config.passo), base, diferem));
    }
}
