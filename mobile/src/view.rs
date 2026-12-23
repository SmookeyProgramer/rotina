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
                    if d.has_categories() {
                        u.primary("Novo compromisso", "newseries");
                    } else {
                        u.text("Crie uma categoria para organizar os compromissos fixos.");
                        u.primary("Criar categoria", "newcat");
                    }
                    for s in &d.series {
                        let id = s.id;
                        let repeat = s.summary();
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
                                s.hours_label(),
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
                    if d.series.is_empty() && d.has_categories() {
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
                    u.text("Rotina 0.7.0  ·  Agenda salva neste dispositivo");
                }
                5 => {
                    if !d.has_categories() {
                        u.text("Escolha o nome e a cor da sua primeira categoria. Você pode editar tudo depois.");
                    }
                    u.primary("Nova categoria", "newcat");
                    let archived = d.cats.values().filter(|c| c.archived).count();
                    if archived > 0 {
                        u.button(
                            &format!(
                                "{} arquivadas ({archived})",
                                if self.show_archived { "Ocultar" } else { "Ver" }
                            ),
                            "archived",
                        );
                        if self.show_archived {
                            u.text("Os vínculos foram preservados. Para reativar uma categoria, toque em Editar e desmarque Arquivada.");
                        }
                    }
                    for (&id, c) in d
                        .cats
                        .iter()
                        .filter(|(_, c)| !c.archived || self.show_archived)
                    {
                        u.card(
                            &c.name,
                            if c.archived { "Arquivada" } else { "Ativa" },
                            &c.color,
                        );
                        let edit = format!("cat:{id}");
                        let transfer = format!("transfer:{id}");
                        let delete = format!("del_cat:{id}");
                        let mut actions = vec![("Editar", edit.as_str())];
                        if d.cats
                            .values()
                            .any(|target| !target.archived && target.id != id)
                        {
                            actions.push(("Transferir", transfer.as_str()))
                        }
                        actions.push(("Excluir", delete.as_str()));
                        u.row(&actions);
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
                        let loose = crate::generate::without_time(d, p);
                        if !loose.is_empty() {
                            u.head("Ao longo do dia");
                            for entry in loose {
                                u.text(entry)
                            }
                        }
                    } else {
                        u.head("O que entra no cronograma?");
                        u.text("Fixos e tarefas sempre aparecem. As tarefas ficam na lista, sem ocupar horários.");
                        u.primary("Só fixos e tarefas", "simple");
                        u.button("Incluir metas marcadas", "simulate");
                        u.text("Revise a simulação antes de aplicar. Gerar do zero só vale ao incluir metas.");
                        u.check(
                            "zero",
                            "Gerar do zero e substituir edições, travas e reservas",
                            false,
                        );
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

    fn flexible(&self, u: &mut Ui, p: Period) {
        let entries = self.data.flexible(p);
        if entries.is_empty() {
            return;
        }
        u.head("Compromissos sem horário");
        for e in entries {
            let s = e.series;
            let mut detail = self.data.cat(s.cat).to_owned();
            if p.kind != 0 {
                detail.push_str(&format!(" · {}", Period::daily(e.day).name()))
            }
            if e.goal > 1 {
                detail.push_str(&format!("\n{}", e.progress()))
            } else if e.done > 0 {
                detail.push_str(" · Concluído")
            }
            u.card(&s.title, detail, color(&self.data, s.cat));
            let key = format!("{}:{}", s.id, date(e.day));
            let add = format!("fixed_plus:{key}");
            let undo = format!("fixed_minus:{key}");
            let mut steps = vec![];
            if e.done < e.goal {
                steps.push((
                    if e.goal == 1 {
                        "Concluir"
                    } else {
                        "+1 execução"
                    },
                    add.as_str(),
                ));
            }
            if e.done > 0 {
                steps.push((
                    if e.goal == 1 { "Reabrir" } else { "Desfazer 1" },
                    undo.as_str(),
                ));
            }
            u.row(&steps);
        }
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
        if d.has_categories() {
            u.row(&[("Novo bloco", "new"), ("Gerar", "tab:6")]);
        } else {
            u.primary("Criar categoria", "newcat");
            u.text("Crie uma categoria para agendar horários. A lista já aceita tarefas avulsas.");
        }
        if self.undo {
            u.button("Desfazer última alteração", "undo")
        }
        if blocks.is_empty() && d.has_categories() {
            u.text("Sem horários reservados.")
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
                detail.push_str(&format!(" · {}", d.fixed_label(b)))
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
        self.flexible(u, p);
        if p.kind == 0 {
            let entries = d.checklist(p);
            if !entries.is_empty() {
                let (done, total) = task_totals(&entries);
                u.head(format!("Tarefas do dia · {done} de {total}"));
                for e in entries.iter().filter(|e| e.done < e.goal) {
                    u.text(format!("{} · {} de {}", e.task.title, e.done, e.goal));
                }
                u.button("Abrir lista do dia", "tab:2");
            }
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
        let (q, opts) = self
            .copied
            .clone()
            .unwrap_or_else(|| (d.plans.get(&p).cloned().unwrap_or_default(), d.options(p)));
        let real = d.totals(p, &d.projected(p));
        if !d.has_categories() {
            u.text("Escolha suas categorias para distribuir as horas.");
            u.primary("Criar categoria", "newcat");
            if q.is_empty() {
                return;
            }
        }
        u.0.push(json!(["capacity", p.cap()]));
        if p.kind == 0 {
            u.check("day0", "Usar cotas neste dia", !opts.off.contains(&0));
        } else if p.kind == 1 {
            u.text("Distribuir as horas nos dias marcados");
            let days: Vec<_> = (0..7)
                .map(|i| {
                    let d = day(p.start, i);
                    json!([
                        format!("day{i}"),
                        format!("{} {}", DAYS[weekday(d) as usize], d.format("%d")),
                        !opts.off.contains(&i)
                    ])
                })
                .collect();
            u.0.push(json!(["planDays", days]));
        } else {
            u.text(format!(
                "{} dias disponíveis. Ajuste as folgas na visão semanal.",
                opts.active(p)
            ));
        }
        u.text("Marque Agendar para reservar horários. As demais metas ficam como referência. Digite 12:00 para 12 horas.");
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
            u.check(
                &format!("use{id}"),
                &format!("Agendar · {}", c.name),
                opts.schedule.contains(&id),
            );
        }
        u.primary("Salvar cotas", "plan");
        u.row(&[("Checklist", "tab:2"), ("Gerar", "tab:6")]);
        u.text(
            "Salve antes de gerar. As folgas valem para a mesma data no dia, na semana e no mês.",
        );
        u.input("source", "Copiar cotas de", date(day(p.start, -1)), "date");
        u.button("Copiar para edição", "copy");
        if d.plans.contains_key(&p) {
            u.button("Excluir organograma", "del_plan")
        }
    }
    fn tasks(&self, u: &mut Ui) {
        self.flexible(u, self.period());
        let d = &self.data;
        let p = self.period();
        let q = d.plans.get(&p);
        if p.kind == 0 {
            u.text("Adicione tarefas por categoria ou use a lista avulsa. A duração é opcional.");
        } else {
            u.text("Para incluir uma tarefa na impressão de um dia, indique a data. A duração é opcional.");
        }
        let entries = d.checklist(p);
        if !entries.is_empty() {
            let (done, total) = task_totals(&entries);
            u.head(format!("Execuções · {done} de {total}"));
        }
        for id in std::iter::once(0).chain(d.cats.keys().copied()) {
            let tasks: Vec<_> = entries
                .iter()
                .copied()
                .filter(|e| e.task.cat == id)
                .collect();
            let quota = q.and_then(|v| v.get(&id)).copied();
            if id != 0 && d.cats[&id].archived && tasks.is_empty() && quota.is_none() {
                continue;
            }
            let n = tasks
                .iter()
                .map(Tick::minutes)
                .sum::<i64>()
                .min(i32::MAX as i64) as i32;
            u.head(d.cat(id));
            if tasks.is_empty() {
                if let Some(m) = quota {
                    u.text(format!("Cota disponível · {}", hm(m)));
                }
            } else {
                let (done, total) = task_totals(&tasks);
                let mut info = format!("Progresso · {done} de {total}");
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
            for e in tasks {
                let t = e.task;
                let id = t.id;
                let mut parts = vec![];
                if let Some(day) = e.day {
                    parts.push(Period::daily(day).name())
                }
                if let Some(m) = t.minutes {
                    parts.push(if e.goal > 1 {
                        format!("{} por vez", hm(m))
                    } else {
                        hm(m)
                    })
                }
                if let Some(r) = &t.rule {
                    parts.push(r.calendar.description(r.goal));
                    parts.push(e.progress());
                }
                if !t.note.is_empty() {
                    parts.push(t.note.clone())
                }
                u.card(
                    format!(
                        "{} {} {}",
                        if e.done == e.goal { "✓" } else { "□" },
                        ICONS[t.icon].1,
                        t.title
                    ),
                    parts.join(" · "),
                    color(d, t.cat),
                );
                if let (Some(_), Some(day)) = (&t.rule, e.day) {
                    let minus = format!("minus:{id}:{}", date(day));
                    let plus = format!("plus:{id}:{}", date(day));
                    let mut steps = vec![];
                    if e.done > 0 {
                        steps.push(("Desfazer 1", minus.as_str()))
                    }
                    if e.done < e.goal {
                        steps.push(("+1 execução", plus.as_str()))
                    }
                    u.row(&steps);
                    u.row(&[
                        ("Editar série", &format!("task:{id}")),
                        ("Excluir série", &format!("del_task:{id}")),
                    ]);
                } else {
                    u.row(&[
                        (
                            if t.done { "Reabrir" } else { "Concluir" },
                            &format!("tick:{id}"),
                        ),
                        ("Editar", &format!("task:{id}")),
                        ("Excluir", &format!("del_task:{id}")),
                    ]);
                }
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
        if p.kind == 0
            && entries
                .iter()
                .any(|e| e.task.rule.is_some() || e.task.p == p)
        {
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
