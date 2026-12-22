package br.com.rotina.core.geracao;

import br.com.rotina.core.dominio.*;
import br.com.rotina.core.tempo.*;
import java.time.LocalDate;
import java.util.*;

/** Simulação pura. Nenhum identificador ou decisão depende do relógio da máquina. */
public final class Gerador {
    private Gerador() { }

    public enum Modo { REGENERAR, DO_ZERO }
    public enum Motivo {
        SEM_FONTE, CONFLITO, FIXO_DIVERGENTE, SEM_COTA, EXCESSO, FORA_DA_JANELA,
        PASSO, MINIMO, LIMITES, SEM_ESPACO, ARQUIVADA, BORDA, RESERVA_COM_FIXO
    }

    public static final class Aviso {
        public final Motivo motivo;
        public final long categoria;
        public final int minutos;
        public final Bloco primeiro, segundo;

        private Aviso(Motivo motivo, long categoria, int minutos, Bloco primeiro, Bloco segundo) {
            this.motivo = motivo;
            this.categoria = categoria;
            this.minutos = minutos;
            this.primeiro = primeiro;
            this.segundo = segundo;
        }
    }

    public static final class Entrada {
        public final Periodo periodo;
        public final Configuracao config;
        public final Modo modo;
        public final List<Organograma> planos;
        public final List<Categoria> categorias;
        public final List<Compromisso> fixos;
        public final List<Bloco> blocos;
        public final List<Intervalo> reservas;

        public Entrada(Periodo periodo, Configuracao config, Modo modo, Collection<Organograma> planos,
                       Collection<Categoria> categorias, Collection<Compromisso> fixos,
                       Collection<Bloco> blocos, Collection<Intervalo> reservas) {
            this.periodo = Objects.requireNonNull(periodo);
            this.config = Objects.requireNonNull(config);
            this.modo = Objects.requireNonNull(modo);
            this.planos = copia(planos);
            this.categorias = ordenar(categorias, Comparator.comparingLong(c -> c.id));
            this.fixos = ordenar(fixos, Comparator.comparingLong(c -> c.id));
            this.blocos = ordenar(blocos, Bloco.ORDEM);
            this.reservas = ordenar(reservas, Comparator.comparingLong(Intervalo::de));
        }
    }

    public static final class Resultado {
        public final Entrada entrada;
        public final Orcamentos.Escolha orcamento;
        public final List<Bloco> blocos, remover;
        public final List<Aviso> avisos;
        public final Map<Long, Integer> faltas;
        public final int semBlocos, disponivelNaGrade;
        public final boolean aplicavel;

        private Resultado(Simulacao s, boolean valido) {
            entrada = s.e;
            orcamento = s.orcamento;
            avisos = copia(s.avisos);
            aplicavel = valido;
            blocos = valido ? ordenar(s.saida, Bloco.ORDEM) : entrada.blocos;
            remover = valido ? copia(s.remover) : Collections.emptyList();
            faltas = Collections.unmodifiableMap(new TreeMap<>(s.faltas));
            int saldo = entrada.periodo.minutos(), livres = 0;
            for (Bloco b : blocos) saldo -= b.horario.minutos(entrada.periodo);
            for (boolean usado : s.ocupado) if (!usado) livres += s.g;
            semBlocos = valido ? saldo : -1;
            disponivelNaGrade = valido ? livres : -1;
        }
    }

    private static <T> List<T> copia(Collection<T> origem) {
        return Collections.unmodifiableList(new ArrayList<>(origem));
    }

    private static <T> List<T> ordenar(Collection<T> origem, Comparator<T> ordem) {
        List<T> lista = new ArrayList<>(origem);
        lista.sort(ordem);
        return Collections.unmodifiableList(lista);
    }

    public static Resultado simular(Entrada dados) { return new Simulacao(dados).executar(); }

    private static final class Simulacao {
        final Entrada e;
        final Orcamentos.Escolha orcamento;
        final int g, porDia;
        final long base, fim;
        final boolean[] ocupado;
        final long[] gerados;
        final List<Bloco> saida = new ArrayList<>(), remover = new ArrayList<>();
        final List<Aviso> avisos = new ArrayList<>();
        final Map<Long, Integer> faltas = new TreeMap<>();
        final Map<Long, int[]> cargas = new TreeMap<>();
        long proximo = -1;

        Simulacao(Entrada entrada) {
            e = entrada;
            g = e.config.passo;
            porDia = 1440 / g;
            base = e.periodo.base();
            fim = base + e.periodo.minutos();
            ocupado = new boolean[e.periodo.minutos() / g];
            gerados = new long[ocupado.length];
            orcamento = Orcamentos.resolver(e.periodo, e.config, e.planos).orElse(null);
            for (Categoria c : e.categorias)
                if (cargas.put(c.id, new int[e.periodo.dias]) != null)
                    throw new IllegalArgumentException("CATEGORIA_DUPLICADA");
            for (Bloco b : e.blocos) proximo = Math.min(proximo, b.id - 1);
        }

        Resultado executar() {
            if (orcamento == null) {
                avisar(Motivo.SEM_FONTE, 0, 0);
                return new Resultado(this, false);
            }
            if (!preservar()) return new Resultado(this, false);
            for (long id : orcamento.plano.cotas.keySet())
                if (!cargas.containsKey(id)) throw new IllegalArgumentException("CATEGORIA_AUSENTE");
            List<Demanda> demandas = new ArrayList<>();
            for (Categoria c : e.categorias) {
                int cota = orcamento.plano.cotas.getOrDefault(c.id, 0);
                int usado = 0;
                for (int v : cargas.get(c.id)) usado += v;
                if (usado > cota) avisar(orcamento.plano.cotas.containsKey(c.id)
                        ? Motivo.EXCESSO : Motivo.SEM_COTA, c.id, usado - cota);
                if (usado >= cota) continue;
                Demanda d = new Demanda(c, cota, usado);
                if (c.arquivada) d.pendente(Motivo.ARQUIVADA);
                else if (d.min > d.max) d.pendente(Motivo.LIMITES);
                else demandas.add(d);
            }
            demandas.sort((a, b) -> {
                int ordem = Long.compare((long) a.disponiveis * b.saldo, (long) b.disponiveis * a.saldo);
                if (ordem == 0) ordem = Integer.compare(b.min, a.min);
                return ordem == 0 ? Long.compare(a.c.id, b.c.id) : ordem;
            });
            for (Demanda d : demandas) d.alocar();
            saida.sort(Bloco.ORDEM);
            for (int i = 1; i < saida.size(); i++)
                if (saida.get(i - 1).horario.sobrepoe(saida.get(i).horario))
                    throw new IllegalStateException("SOBREPOSICAO_INTERNA");
            return new Resultado(this, true);
        }

        void avisar(Motivo motivo, long id, int minutos) {
            avisos.add(new Aviso(motivo, id, minutos, null, null));
        }

        /** Mantém os vizinhos para detectar conflito com a parte externa de um fixo noturno. */
        boolean preservar() {
            Map<Long, Map<LocalDate, Bloco>> materializados = new HashMap<>();
            List<Bloco> candidatos = new ArrayList<>();
            for (Bloco b : e.blocos) {
                boolean borda = b.horario.de() < base || b.horario.ate() > fim;
                if (borda && b.horario.minutos(e.periodo) > 0) avisar(Motivo.BORDA, b.categoria, b.horario.minutos(e.periodo));
                if (borda || b.concluido() || b.origem == Bloco.Origem.FIXO ||
                        (e.modo == Modo.REGENERAR && b.protegido())) candidatos.add(b);
                else remover.add(b);
                if (b.compromisso != null)
                    materializados.computeIfAbsent(b.compromisso, k -> new HashMap<>()).put(b.horario.dia, b);
            }
            for (Compromisso c : e.fixos) {
                for (int dia = -2; dia <= e.periodo.dias; dia++) {
                    LocalDate data = e.periodo.inicio.plusDays(dia);
                    Intervalo h = c.ocorrencia(data);
                    Bloco antigo = materializados.getOrDefault(c.id, Collections.emptyMap()).get(data);
                    if (antigo != null && antigo.horario.minutos(e.periodo) > 0 &&
                            (!antigo.horario.equals(h) || antigo.categoria != c.categoria)) {
                        avisos.add(new Aviso(Motivo.FIXO_DIVERGENTE, c.categoria, 0, antigo, null));
                        return false;
                    }
                    if (h != null && antigo == null)
                        candidatos.add(new Bloco(proximo--, c.categoria, h, c.titulo, "", Bloco.Origem.FIXO,
                                c.id, false, false, null));
                }
            }
            candidatos.sort(Bloco.ORDEM);
            Bloco anterior = null;
            for (Bloco b : candidatos) {
                boolean interno = b.horario.minutos(e.periodo) > 0;
                if (anterior != null && anterior.horario.sobrepoe(b.horario) &&
                        (interno || anterior.horario.minutos(e.periodo) > 0)) {
                    avisos.add(new Aviso(Motivo.CONFLITO, b.categoria, 0, anterior, b));
                    return false;
                }
                if (anterior == null || anterior.horario.ate() <= b.horario.ate()) anterior = b;
                if (!interno) continue;
                saida.add(b);
                marcar(b.horario, b.categoria);
            }
            if (e.modo == Modo.REGENERAR)
                for (Intervalo h : e.reservas) if (h.minutos(e.periodo) > 0) marcar(h, 0);
            return true;
        }

        void marcar(Intervalo h, long categoria) {
            int a = (int) Math.max(0, h.de() - base);
            int b = (int) Math.min(fim - base, h.ate() - base);
            if (categoria == 0) for (int i = a / g; i < (b + g - 1) / g; i++) {
                if (ocupado[i]) {
                    avisar(Motivo.RESERVA_COM_FIXO, 0, h.minutos(e.periodo));
                    break;
                }
            }
            Arrays.fill(ocupado, a / g, (b + g - 1) / g, true);
            if (categoria == 0) return;
            int[] carga = cargas.get(categoria);
            if (carga == null) throw new IllegalArgumentException("CATEGORIA_AUSENTE");
            while (a < b) {
                int dia = a / 1440;
                int corte = Math.min(b, (dia + 1) * 1440);
                carga[dia] += corte - a;
                a = corte;
            }
        }

        private final class Demanda {
            final Categoria c;
            final int min, max;
            final int[] carga, meta;
            int saldo, disponiveis, fora;
            boolean cabemDois;
            int[] preferidos;
            Melhor melhor;

            Demanda(Categoria categoria, int cota, int usado) {
                c = categoria;
                min = c.minimo == null ? 1 : (c.minimo + g - 1) / g;
                max = c.maximo == null ? porDia : c.maximo / g;
                saldo = cota - usado;
                carga = cargas.get(c.id);
                meta = new int[carga.length];
                List<Integer> dias = new ArrayList<>();
                for (int d = 0; d < carga.length; d++) dias.add(d);
                dias.sort(Comparator.comparingInt(d -> carga[d]));
                int passos = cota / g;
                for (int i = 0; i < dias.size(); i++)
                    meta[dias.get(i)] = (passos / dias.size() + (i < passos % dias.size() ? 1 : 0)) * g;
                for (int i = 0; i < ocupado.length; i++)
                    if (!ocupado[i] && c.preferido(i * g % 1440)) disponiveis++;
            }

            void pendente(Motivo motivo) {
                faltas.put(c.id, saldo);
                avisar(motivo, c.id, saldo);
            }

            void alocar() {
                preferidos = new int[ocupado.length + 1];
                for (int i = 0; i < ocupado.length; i++)
                    preferidos[i + 1] = preferidos[i] + (c.preferido(i * g % 1440) ? 1 : 0);
                while (saldo / g >= min) {
                    melhor = new Melhor();
                    cabemDois = saldo / g >= 2 * min && haEspacoParaSaldo();
                    int livres = 0, janela = 0;
                    for (int i = ocupado.length - 1; i >= 0; i--) {
                        livres = ocupado[i] ? 0 : livres + 1;
                        janela = preferidos[i + 1] == preferidos[i] ? 0 : janela + 1;
                        int limite = Math.min(Math.min(livres, max), saldo / g);
                        if (limite < min) continue;
                        int dia = i / porDia;
                        int ateNoite = porDia - i % porDia;
                        int alvo = (meta[dia] - carga[dia] + g / 2) / g;
                        testar(i, limite, limite);
                        testar(i, min, limite);
                        testar(i, janela, limite);
                        testar(i, saldo / g - min, limite);
                        testar(i, Math.min(alvo, ateNoite), limite);
                        testar(i, ateNoite, limite);
                        if (limite > ateNoite)
                            testar(i, ateNoite + (meta[dia + 1] - carga[dia + 1] + g / 2) / g, limite);
                    }
                    if (melhor.tamanho == 0) break;
                    int i = melhor.posicao, n = melhor.tamanho;
                    Intervalo h = new Intervalo(e.periodo.inicio.plusDays(i / porDia), i % porDia * g, n * g);
                    saida.add(new Bloco(proximo--, c.id, h, "", "", Bloco.Origem.GERADO, null, false, false, null));
                    marcar(h, c.id);
                    Arrays.fill(gerados, i, i + n, c.id);
                    saldo -= n * g;
                    fora += (n - melhor.preferencia) * g;
                }
                preferidos = null;
                if (saldo > 0) pendente(saldo < g ? Motivo.PASSO : saldo / g < min ? Motivo.MINIMO : Motivo.SEM_ESPACO);
                if (fora > 0) avisar(Motivo.FORA_DA_JANELA, c.id, fora);
            }

            // Uma cota divisível não garante que haja duas lacunas na agenda.
            boolean haEspacoParaSaldo() {
                int seguidos = 0, uteis = 0, blocos = 0;
                for (boolean usado : ocupado) {
                    seguidos = usado ? 0 : seguidos + 1;
                    if (seguidos == min) uteis += min;
                    else if (seguidos > min) uteis++;
                    if (seguidos == min || seguidos == 2 * min) blocos++;
                    if (blocos >= 2 && uteis >= saldo / g) return true;
                }
                return false;
            }

            int ganho(int dia, int minutos) {
                int falta = meta[dia] - carga[dia];
                return minutos * (2 * falta - minutos);
            }

            void testar(int i, int n, int limite) {
                if (n < min || n > limite) return;
                // Não tornar o saldo impossível se um corte menor ainda comportar dois blocos.
                int restante = saldo / g - n;
                if (restante > 0 && restante < min && cabemDois) return;
                int dia = i / porDia;
                int hoje = Math.min(n, porDia - i % porDia);
                int ganho = ganho(dia, hoje * g);
                if (hoje < n) ganho += ganho(dia + 1, (n - hoje) * g);
                int preferencia = preferidos[i + n] - preferidos[i];
                int resto = saldo / g - n;
                boolean viavel = resto == 0 || resto >= min;
                boolean vizinho = (i > 0 && gerados[i - 1] == c.id) ||
                        (i + n < gerados.length && gerados[i + n] == c.id);
                if (melhor.tamanho > 0) {
                    int ordem = Integer.compare(ganho, melhor.ganho);
                    if (ordem == 0) ordem = Integer.compare(preferencia * melhor.tamanho, melhor.preferencia * n);
                    if (ordem == 0) ordem = Boolean.compare(viavel, melhor.viavel);
                    if (ordem == 0) ordem = Boolean.compare(vizinho, melhor.vizinho);
                    if (ordem == 0) ordem = Integer.compare(n, melhor.tamanho);
                    if (ordem < 0 || (ordem == 0 && i >= melhor.posicao)) return;
                }
                melhor.ganho = ganho;
                melhor.preferencia = preferencia;
                melhor.viavel = viavel;
                melhor.vizinho = vizinho;
                melhor.posicao = i;
                melhor.tamanho = n;
            }
        }
    }

    private static final class Melhor {
        int ganho, preferencia, posicao, tamanho;
        boolean viavel, vizinho;
    }
}
