use crate::{model::*, paper, session::Session, ui::Ui};
use anyhow::Result;
use serde_json::{json, Value};

const TITLES: [&str; 9] = [
    "Agenda",
    "Organogramas",
    "Checklist",
    "Compromissos fixos",
    "Mais",
    "Categorias",
    "Gerar cronograma",
    "Impressão",
    "Ajustes e backup",
];
const PAGE: usize = 12;
fn title(b: &Block, data: &Data) -> String {
    if b.name.trim().is_empty() {
        data.cat(b.cat).to_string()
    } else {
        b.name.clone()
    }
}
fn color(data: &Data, id: Id) -> &str {
    data.cats.get(&id).map_or("#D5B57C", |c| c.color.as_str())
}
impl Session {
    pub fn view(&self, msg: &str) -> Result<Value> {
        let mut u = Ui::default();
        let p = self.period();
        let d = &self.data;
        let editing = self.form.is_some() || self.draft.is_some() || self.proposal.is_some();
        let mut header = TITLES[self.tab];
        if let Some(f) = &self.form {
            header = f.title();
            u.form(f, d)
        } else {
            if matches!(self.tab, 0 | 1 | 2 | 6 | 7) && !editing {
                let modes = [
                    ("Dia", "period:0"),
                    ("Semana", "period:1"),
                    ("Mês", "period:2"),
                ];
                u.0.push(json!([
                    "modes",
                    &modes[..if self.tab == 7 { 2 } else { 3 }],
                    self.kind
                ]));
                u.0.push(json!(["date", p.name(), date(self.date)]));
                if self.tab == 7 {
                    u.row(&[
                        ("Imprimir hoje", "print_today"),
                        ("Escolher data", "choose"),
                    ]);
                } else {
                    u.0.push(json!([
                        "tools",
                        date(self.date) == date(today()) && self.kind == 0
                    ]));
                }
            }
            match self.tab {
                0 => self.agenda(&mut u),
                1 => self.plan(&mut u),
                2 => self.tasks(&mut u),
                3 => {
                    u.primary("Novo compromisso", "newseries");
                    for s in &d.series {
                        let id = s.id;
                        let mut repeat = format!(
                            "A cada {} {}",
                            s.every,
                            ["dia(s)", "semana(s)", "mês(es)", "ano(s)"][s.unit]
                        );
                        if s.unit == 1 {
                            repeat.push_str(" · ");
                            repeat.push_str(
                                &DAYS
                                    .iter()
                                    .enumerate()
                                    .filter_map(|(i, v)| (s.mask & (1 << i) != 0).then_some(*v))
                                    .collect::<Vec<_>>()
                                    .join(", "),
                            );
                        }
                        let next = s
                            .upcoming(today())
                            .into_iter()
                            .map(date)
                            .collect::<Vec<_>>();
                        u.card(
                            &s.title,
                            format!(
                                "{} · {}\n{}\n{} – {}\n{}",
                                d.cat(s.cat),
                                range(s.t, s.n),
                                repeat,
                                date(s.start),
                                s.end.map_or("sem fim".into(), date),
                                if next.is_empty() {
                                    "Sem próximas datas".into()
                                } else {
                                    next.join("  ·  ")
                                }
                            ),
                            color(d, s.cat),
                        );
                        if s.end.is_none_or(|end| end >= today()) {
                            u.row(&[
                                ("Editar", &format!("series:{id}")),
                                ("Encerrar", &format!("stop:{id}")),
                            ]);
                        }
                    }
                    if d.series.is_empty() {
                        u.text("Cadastre uma atividade com data inicial, intervalo e fim opcional. Você pode criar exceções para uma única data.")
                    }
                }
                4 => {
                    u.head("Planejamento");
                    for (label, cmd) in [
                        ("Categorias", "tab:5"),
                        ("Gerar cronograma", "tab:6"),
                        ("Impressão e PDF", "tab:7"),
                        ("Ajustes e backup", "tab:8"),
                    ] {
                        u.button(label, cmd)
                    }
                    if self.undo {
                        u.button("Desfazer última alteração", "undo")
                    }
                    u.0.push(json!(["motto", "MEMENTO MORI   ·   ESTO VIR"]));
                    u.text("Rotina 0.4.0  ·  Agenda salva neste dispositivo");
                }
                5 => {
                    u.primary("Nova categoria", "newcat");
                    for (&id, c) in &d.cats {
                        u.card(
                            &c.name,
                            if c.archived { "Arquivada" } else { "Ativa" },
                            &c.color,
                        );
                        u.row(&[
                            ("Editar", &format!("cat:{id}")),
                            ("Transferir", &format!("transfer:{id}")),
                            ("Excluir", &format!("del_cat:{id}")),
                        ]);
                    }
                }
                6 => {
                    if let Some(g) = &self.proposal {
                        u.head(format!("Simulação · {}", p.name()));
                        u.text(format!("{} livres · {} blocos", hm(g.free), g.blocks.len()));
                        for w in &g.warnings {
                            u.text(w)
                        }
                        for (id, n) in &g.quota {
                            u.text(format!("{} · {}", d.cat(*id), hm(*n)))
                        }
                        u.primary("Aplicar ao cronograma", "apply");
                        u.button("Descartar simulação", "back");
                        for b in &g.blocks {
                            u.text(format!(
                                "{} · {} · {}",
                                date(b.d),
                                range(b.t, b.n),
                                title(b, d)
                            ))
                        }
                    } else {
                        u.text("A simulação usa as cotas salvas. Confira a proposta antes de aplicá-la.");
                        u.check(
                            "zero",
                            "Gerar do zero e substituir edições, travas e reservas",
                            false,
                        );
                        u.primary("Simular", "simulate");
                        u.button("Ver cotas", "tab:1");
                    }
                }
                7 => self.print_view(&mut u)?,
                _ => {
                    u.head("Calendário");
                    u.select(
                        "step",
                        "Intervalo de edição",
                        &["5 min", "10 min", "15 min", "30 min"],
                        [5, 10, 15, 30]
                            .iter()
                            .position(|i| *i == d.step)
                            .unwrap_or(2),
                    );
                    u.select("week", "Início da semana", &DAYS, (d.week - 1) as usize);
                    u.primary("Salvar ajustes", "settings");
                    u.head("Cópia de segurança");
                    u.text("O arquivo .db inclui toda a agenda. Escolha uma pasta privada. Ao restaurar, confira os totais antes de substituir os dados.");
                    u.button("Salvar cópia", "backup");
                    u.button("Restaurar de um arquivo", "restore");
                    u.button("Recarregar agenda", "reload");
                }
            }
        }
        Ok(
            json!({"title":header,"items":u.0,"tab":self.tab.min(4),"back":editing||self.tab>4,
            "message":msg,"draft":self.copied.is_some()||self.draft.is_some()||self.form.is_some(),
            "tabs":["Agenda","Horas","Lista","Fixos","Mais"]}),
        )
    }

    fn agenda(&self, u: &mut Ui) {
        let d = &self.data;
        let p = self.period();
        let blocks = d.projected(p);
        let sums = d.totals(p, &blocks);
        let total = sums.values().map(|(n, _)| n).sum::<i32>();
        let done = sums.values().map(|(_, n)| n).sum::<i32>();
        u.0.push(json!([
            "summary",
            hm(total),
            hm(done),
            hm(p.cap() - total),
            total,
            p.cap()
        ]));
        u.row(&[("Novo bloco", "new"), ("Gerar", "tab:6")]);
        if self.undo {
            u.button("Desfazer última alteração", "undo")
        }
        if blocks.is_empty() {
            u.text("Nenhum horário neste período. Crie um bloco ou gere o cronograma a partir das cotas.")
        }
        if !blocks.is_empty() {
            u.head("Programação");
        }
        let offset = self
            .page
            .saturating_mul(PAGE)
            .min(blocks.len().saturating_sub(1));
        for (i, b) in blocks.iter().enumerate().skip(offset).take(PAGE) {
            let mut detail = if p.kind == 0 && b.d == self.date {
                d.cat(b.cat).to_string()
            } else {
                format!("{} · {}", date(b.d), d.cat(b.cat))
            };
            if (b.pos(today())..b.pos(today()) + b.n).contains(&now_minutes()) {
                detail.push_str(" · Agora");
            }
            if b.fixed.is_some() {
                detail.push_str(" · Fixo")
            }
            if b.locked {
                detail.push_str(" · Travado")
            }
            if b.done() {
                detail.push_str(&format!(
                    "\nRealizado · {}",
                    hm(b.actual.iter().map(|x| x.n).sum())
                ))
            }
            if !b.note.is_empty() {
                detail.push('\n');
                detail.push_str(&b.note)
            }
            let mut more = vec![
                ("Tempo realizado", format!("record:{i}")),
                ("Duplicar", format!("clone:{i}")),
            ];
            if b.fixed.is_none() {
                more.push(("Editar bloco", format!("edit:{i}")));
                more.push((
                    if b.locked { "Destravar" } else { "Travar" },
                    format!("lock:{i}"),
                ));
                if !b.done() {
                    more.push(("Dividir", format!("split:{i}")));
                    more.push(("Reservar a faixa livre", format!("reserve:{i}")));
                    more.push(("Remover bloco", format!("remove:{i}")));
                }
            }
            u.0.push(json!([
                "block",
                title(b, d),
                detail,
                color(d, b.cat),
                range(b.t, b.n),
                b.done(),
                format!("done:{i}"),
                more
            ]));
        }
        if self.page > 0 {
            u.button("Blocos anteriores", &format!("page:{}", self.page - 1))
        }
        if offset + PAGE < blocks.len() {
            u.button("Próximos blocos", &format!("page:{}", self.page + 1))
        }
        if p.kind == 0 {
            for &(day, t, end) in &d.gaps {
                if day == self.date {
                    u.button(
                        &format!("Liberar reserva · {}", range(t, end - t)),
                        &format!("release:{t}"),
                    )
                }
            }
            u.input(
                "notes",
                "Anotações do dia",
                d.notes.get(&self.date).cloned().unwrap_or_default(),
                "multi",
            );
            u.button("Salvar anotação", "notes");
        } else {
            for (&day, txt) in d.notes.iter().filter(|(day, _)| p.contains(**day)) {
                u.text(format!("{} · {}", date(day), txt))
            }
        }
        if !sums.is_empty() {
            u.head("Por categoria");
        }
        for (id, (a, b)) in sums {
            u.text(format!(
                "{} · {} previstas · {} realizadas",
                d.cat(id),
                hm(a),
                hm(b)
            ))
        }
    }
    fn plan(&self, u: &mut Ui) {
        let p = self.period();
        let d = &self.data;
        let q = self
            .copied
            .as_ref()
            .or_else(|| d.plans.get(&p))
            .cloned()
            .unwrap_or_default();
        let real = d.totals(p, &d.projected(p));
        u.0.push(json!(["capacity", p.cap()]));
        for (&id, c) in &d.cats {
            if c.archived && !q.contains_key(&id) {
                continue;
            }
            let n = *q.get(&id).unwrap_or(&0);
            let actual = real.get(&id).map_or(0, |x| x.1);
            u.0.push(json!([
                "quota",
                format!("q{id}"),
                c.name,
                n,
                actual,
                c.color
            ]));
        }
        u.primary("Salvar cotas", "plan");
        u.row(&[("Checklist", "tab:2"), ("Gerar", "tab:6")]);
        u.text("A checklist e o gerador usam as cotas salvas.");
        u.input("source", "Copiar cotas de", date(day(p.start, -1)), "date");
        u.button("Copiar para edição", "copy");
        if d.plans.contains_key(&p) {
            u.button("Excluir organograma", "del_plan")
        }
    }
    fn tasks(&self, u: &mut Ui) {
        let d = &self.data;
        let p = self.period();
        let q = d.plans.get(&p);
        if p.kind == 0 {
            u.text("Adicione tarefas por categoria ou use a lista avulsa. A duração é opcional.");
        } else {
            u.text("Para incluir uma tarefa na impressão de um dia, indique a data. A duração é opcional.");
        }
        for id in d.cats.keys().copied().chain([0]) {
            let tasks: Vec<_> = d.tasks.iter().filter(|t| t.p == p && t.cat == id).collect();
            let quota = q.and_then(|v| v.get(&id)).copied();
            if id != 0 && d.cats[&id].archived && tasks.is_empty() && quota.is_none() {
                continue;
            }
            let n = tasks
                .iter()
                .filter_map(|t| t.minutes)
                .map(i64::from)
                .sum::<i64>()
                .min(i32::MAX as i64) as i32;
            u.head(d.cat(id));
            if tasks.is_empty() {
                if let Some(m) = quota {
                    u.text(format!("Cota disponível · {}", hm(m)));
                }
            } else {
                let done = tasks.iter().filter(|t| t.done).count();
                let mut info = format!("Progresso · {done} de {}", tasks.len());
                if n > 0 {
                    info.push_str(&format!("  ·  {}", hm(n)));
                }
                if let Some(m) = quota {
                    info.push_str(&format!("  ·  Cota {}", hm(m)));
                }
                u.text(info);
            }
            if let Some(m) = quota {
                u.bar(n, m, color(d, id))
            }
            for t in tasks {
                let id = t.id;
                let mut parts = vec![];
                if let Some(day) = t.day {
                    parts.push(date(day))
                }
                if let Some(m) = t.minutes {
                    parts.push(hm(m))
                }
                if !t.note.is_empty() {
                    parts.push(t.note.clone())
                }
                u.card(
                    format!(
                        "{} {} {}",
                        if t.done { "✓" } else { "□" },
                        ICONS[t.icon].1,
                        t.title
                    ),
                    parts.join(" · "),
                    color(d, t.cat),
                );
                u.row(&[
                    (
                        if t.done { "Reabrir" } else { "Concluir" },
                        &format!("tick:{id}"),
                    ),
                    ("Editar", &format!("task:{id}")),
                    ("Excluir", &format!("del_task:{id}")),
                ])
            }
            u.button(
                &format!(
                    "+  {}",
                    if id == 0 {
                        "Tarefa avulsa"
                    } else {
                        "Nova tarefa"
                    }
                ),
                &format!("newtask:{id}"),
            );
        }
        if p.kind == 0 && d.tasks.iter().any(|t| t.p == p) {
            u.button("Apagar checklist do dia", "clear")
        }
    }
    fn print_view(&self, u: &mut Ui) -> Result<()> {
        let p = self.period();
        let blocks = self.data.projected(p);
        u.row(&[
            ("Salvar PDF", "pdf"),
            (
                if p.kind == 1 {
                    "Imprimir semana"
                } else {
                    "Imprimir dia"
                },
                "print",
            ),
        ]);
        if let Some(lines) = &self.draft {
            u.head(format!("Revisão · {}", p.name()));
            u.text("As edições afetam a folha. Use Aplicar para alterar a agenda. Horários fixos são protegidos.");
            for (i, l) in lines.iter().enumerate() {
                u.input(&format!("name{i}"), "Título", &l.title, "text");
                u.input(&format!("cat{i}"), "Categoria na impressão", &l.cat, "text");
                if l.b.fixed.is_some() {
                    u.text(format!("Fixo · {} – {}", l.from, l.to))
                } else {
                    u.input(&format!("start{i}"), "Início", &l.from, "time");
                    u.input(&format!("end{i}"), "Fim", &l.to, "time")
                }
                u.row(&[
                    ("Subir", &format!("up:{i}")),
                    ("Descer", &format!("down:{i}")),
                ]);
                if !l.b.protected() {
                    u.button("Omitir da folha", &format!("omit:{i}"))
                }
            }
            u.primary("Aplicar à agenda", "apply_print");
            u.button("Descartar revisão", "back");
        } else {
            if p.kind == 0 {
                u.button("Revisar horários do dia", "review")
            }
            let lines = paper::draft(&self.data, p, &blocks);
            let pages = paper::layout(&self.data, p, &blocks, &lines)?;
            for (i, page) in pages.iter().enumerate() {
                u.head(format!("Folha {} de {}", i + 1, pages.len()));
                let mut txt = String::new();
                for item in page {
                    match item {
                        paper::Item::Text(_, _, _, s) => {
                            txt.push_str(s);
                            txt.push('\n')
                        }
                        paper::Item::Box(_, _, checked) => {
                            txt.push_str(if *checked { "✓ " } else { "□ " })
                        }
                        _ => (),
                    }
                }
                u.text(txt);
            }
        }
        Ok(())
    }
}
