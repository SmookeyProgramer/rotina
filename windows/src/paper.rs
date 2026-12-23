use crate::{db::Action, model::*};
use anyhow::{ensure, Context, Result};
use std::{fmt::Write, path::Path};
#[derive(Clone, PartialEq)]
pub struct Line {
    pub b: Block,
    pub cat: String,
    pub title: String,
    pub from: String,
    pub to: String,
}
pub fn draft(data: &Data, p: Period, blocks: &[Block]) -> Vec<Line> {
    blocks
        .iter()
        .map(|b| {
            let a = b.pos(p.start).max(0);
            Line {
                b: b.clone(),
                cat: data.cat(b.cat).to_owned(),
                title: b.name.clone(),
                from: clock(a),
                to: clock(a + b.minutes(p)),
            }
        })
        .collect()
}
fn limits(line: &Line) -> Result<(i32, i32)> {
    let a = minute(&line.from)?;
    let b = if line.to == "24:00" {
        1440
    } else {
        minute(&line.to)?
    };
    ensure!(
        b > a,
        "O fim da faixa de impressão deve ser posterior ao início."
    );
    Ok((a, b))
}
pub fn changes(data: &Data, p: Period, blocks: &[Block], lines: &[Line]) -> Result<Action> {
    ensure!(p.kind == 0, "Aplique a partir da visão diária.");
    let mut delete = vec![];
    let mut save = vec![];
    for b in blocks {
        let Some(l) = lines.iter().find(|x| x.b.id == b.id) else {
            ensure!(!b.protected(), "O rascunho omite um item protegido.");
            delete.push(b.id);
            continue;
        };
        let (a, z) = limits(l)?;
        let mut new = b.clone();
        let old = b.pos(p.start);
        if a != old.max(0) || z != (old + b.n).min(1440) {
            ensure!(b.fixed.is_none(), "Ajuste o horário na série fixa.");
            ensure!(
                (old >= 0 || a == 0) && (old + b.n <= 1440 || z == 1440),
                "Mantenha a borda do bloco noturno."
            );
            let start = if old < 0 { old } else { a };
            new.t = start.rem_euclid(1440);
            new.n = if old + b.n > 1440 { old + b.n } else { z } - start;
            ensure!(
                new.n <= 1440 && new.t % data.step == 0 && new.n % data.step == 0,
                "Confira a duração e o intervalo configurado."
            );
        }
        new.name = l.title.clone();
        if &new != b {
            new.edited = true;
            save.push(new)
        }
    }
    ensure!(
        !delete.is_empty() || !save.is_empty(),
        "Não há alterações de agenda para aplicar."
    );
    Ok(Action::Blocks {
        delete,
        save,
        reserve: true,
        clear: None,
    })
}

#[derive(Clone, Debug)]
pub enum Item {
    Text(f32, f32, f32, String),
    Rule(f32, f32, f32, f32),
    Box(f32, f32, bool),
}
pub type Page = Vec<Item>;
struct Layout {
    pages: Vec<Page>,
    y: f32,
}
impl Layout {
    fn room(&mut self, h: f32) {
        if self.pages.is_empty() || self.y + h > 713.0 {
            self.pages.push(vec![]);
            self.y = 91.0;
        }
    }
    fn row(&mut self, text: &str, check: Option<bool>, size: f32) {
        let width = if check.is_some() { 73 } else { 76 };
        let mut first = true;
        for paragraph in text.lines() {
            let mut rest = paragraph.trim();
            while !rest.is_empty() {
                let mut end = rest
                    .char_indices()
                    .nth(width)
                    .map(|p| p.0)
                    .unwrap_or(rest.len());
                if end < rest.len() {
                    if let Some(i) = rest[..end].rfind(' ') {
                        if i > 0 {
                            end = i
                        }
                    }
                }
                self.room(14.0);
                let page = self.pages.last_mut().unwrap();
                if let Some(done) = check.filter(|_| first) {
                    page.push(Item::Box(43., self.y - 9., done));
                }
                page.push(Item::Text(
                    if check.is_some() { 61. } else { 43. },
                    self.y,
                    size,
                    rest[..end].to_string(),
                ));
                first = false;
                self.y += 14.4;
                rest = rest[end..].trim_start();
            }
        }
    }
    fn section(&mut self, s: &str) {
        self.room(38.);
        self.y += 6.;
        self.row(&s.to_uppercase(), None, 11.5);
    }
    fn task(&mut self, data: &Data, entry: &Tick<'_>) {
        let t = entry.task;
        let time = t
            .minutes
            .map(|m| {
                if entry.goal > 1 {
                    format!("  ({} por vez)", hm(m))
                } else {
                    format!("  ({})", hm(m))
                }
            })
            .unwrap_or_default();
        self.row(
            &format!(
                "{} · {} {}{}",
                data.cat(t.cat),
                ICONS[t.icon].1,
                t.title,
                time
            ),
            Some(entry.done == entry.goal),
            10.5,
        );
        if entry.goal > 1 {
            self.progress(entry.progress(), entry.goal - entry.done);
        }
        if !t.note.is_empty() {
            self.row(&format!("Nota · {}", t.note), None, 10.5)
        }
    }
    fn progress(&mut self, label: String, left: i32) {
        self.row(&format!("Progresso · {label}"), None, 10.);
        // Uma caixa para cada execução pendente na folha de papel.
        for start in (0..left).step_by(15) {
            self.row(&"[ ] ".repeat((left - start).min(15) as usize), None, 10.);
        }
    }
    fn totals(&mut self, v: Vec<String>) {
        let mut line = String::new();
        for item in v {
            if !line.is_empty() && line.chars().count() + item.chars().count() > 71 {
                self.row(&line, None, 10.5);
                line.clear();
            }
            if !line.is_empty() {
                line.push_str("   /   ")
            }
            line.push_str(&item)
        }
        self.row(&line, None, 10.5)
    }
}
pub fn layout(data: &Data, p: Period, blocks: &[Block], lines: &[Line]) -> Result<Vec<Page>> {
    let mut out = Layout {
        pages: vec![],
        y: 0.,
    };
    out.room(0.);
    if let Some(q) = data.plans.get(&p).filter(|q| !q.is_empty()) {
        out.section("Cotas por categoria");
        out.totals(
            q.iter()
                .map(|(&id, &n)| {
                    format!(
                        "{} {}{}",
                        data.cat(id),
                        hm(n),
                        if data.references.get(&p).is_some_and(|r| r.contains(&id)) {
                            " (referência)"
                        } else {
                            ""
                        }
                    )
                })
                .collect(),
        )
    }
    let off = data.options(p).off;
    if !off.is_empty() {
        out.row(
            &format!(
                "Sem cotas · {}",
                off.iter()
                    .map(|i| date(day(p.start, *i)))
                    .collect::<Vec<_>>()
                    .join(", ")
            ),
            None,
            10.,
        );
    }
    let tasks = data.checklist(p);
    let flexible = data.flexible(p);
    let mut sums = Map::<String, i32>::new();
    if p.kind == 0 {
        if !lines.is_empty() {
            out.section("Horários")
        }
        for l in lines {
            let (a, z) = limits(l)?;
            *sums.entry(l.cat.clone()).or_default() += z - a;
            out.row(
                &format!(
                    "{}–{}   {}{} · {}",
                    clock(a),
                    clock(z),
                    if l.b.fixed.is_some() {
                        format!("[{}] ", data.fixed_label(&l.b))
                    } else {
                        String::new()
                    },
                    l.cat,
                    l.title
                ),
                Some(l.b.done()),
                10.5,
            )
        }
    } else {
        let mut first = true;
        for t in tasks.iter().filter(|t| t.day.is_none()) {
            if first {
                out.section("Semana · sem dia definido");
                first = false
            }
            out.task(data, t)
        }
    }
    for i in 0..p.days() {
        let d = day(p.start, i);
        let mut section = false;
        if p.kind == 1 {
            for b in blocks.iter().filter(|b| b.d == d || (i == 0 && b.d < d)) {
                if !section {
                    out.section(&Period::daily(d).name());
                    section = true
                }
                let when = if b.d < d {
                    format!("00:00 – {} (continuação)", clock(b.pos(d) + b.n))
                } else {
                    range(b.t, b.n)
                };
                out.row(
                    &format!(
                        "{}   {}{} · {}",
                        when,
                        if b.fixed.is_some() {
                            format!("[{}] ", data.fixed_label(b))
                        } else {
                            String::new()
                        },
                        data.cat(b.cat),
                        b.name
                    ),
                    Some(b.done()),
                    10.5,
                )
            }
        }
        for e in flexible.iter().filter(|e| e.day == d) {
            if p.kind == 1 && !section {
                out.section(&Period::daily(d).name());
                section = true;
            }
            out.row(
                &format!(
                    "[Fixo sem horário] {} · {}",
                    data.cat(e.series.cat),
                    e.series.title
                ),
                Some(e.done == e.goal),
                10.5,
            );
            if e.goal > 1 {
                out.progress(e.progress(), e.goal - e.done);
            }
        }
        for t in tasks.iter().filter(|t| t.day == Some(d)) {
            if !section {
                out.section(&if p.kind == 0 {
                    "Tarefas".to_string()
                } else {
                    Period::daily(d).name()
                });
                section = true
            }
            out.task(data, t)
        }
        if let Some(note) = data.notes.get(&d) {
            if p.kind == 1 && !section {
                out.section(&Period::daily(d).name())
            }
            out.row(&format!("Anotações · {note}"), None, 10.5)
        }
    }
    if !sums.is_empty() {
        out.section("Resumo · horários");
        out.totals(
            sums.into_iter()
                .map(|(s, n)| format!("{s} {}", hm(n)))
                .collect(),
        )
    }
    if out.pages[0].is_empty() {
        out.row("Nenhum item para este período.", None, 10.5)
    }
    let n = out.pages.len();
    for (i, page) in out.pages.iter_mut().enumerate() {
        page.push(Item::Text(
            43.,
            59.,
            15.,
            format!("{}{}", if p.kind == 1 { "Semana  " } else { "" }, p.name()),
        ));
        page.push(Item::Text(480., 59., 11., format!("{} / {n}", i + 1)));
        for y in [73., 723., 758., 778., 798.] {
            page.push(Item::Rule(43., y, 552., y))
        }
        page.push(Item::Text(43., 741., 10.5, "Anotações".into()))
    }
    Ok(out.pages)
}
pub fn primitives(page: &Page) -> Page {
    let mut v = vec![];
    for item in page {
        match item {
            &Item::Box(x, y, done) => {
                for (a, b, c, d) in [
                    (x, y, x + 10., y),
                    (x, y, x, y + 10.),
                    (x + 10., y, x + 10., y + 10.),
                    (x, y + 10., x + 10., y + 10.),
                ] {
                    v.push(Item::Rule(a, b, c, d))
                }
                if done {
                    v.push(Item::Rule(x + 1., y + 5., x + 4., y + 8.));
                    v.push(Item::Rule(x + 4., y + 8., x + 9., y + 1.));
                }
            }
            other => v.push(other.clone()),
        }
    }
    v
}

fn encoded(s: &str) -> Result<String> {
    let mut out = String::new();
    for ch in s.chars() {
        let v = match ch {
            '\t' => 32,
            ' '..='~' | '\u{a0}'..='ÿ' => ch as u32,
            _ => {
                128 + "€�‚ƒ„…†‡ˆ‰Š‹Œ�Ž��‘’“”•–—˜™š›œ�žŸ"
                    .chars()
                    .position(|x| x == ch && x != '�')
                    .with_context(|| {
                        format!("O caractere {ch} é incompatível com o PDF. Revise o texto.")
                    })? as u32
            }
        };
        write!(out, "{v:02X}")?;
    }
    Ok(out)
}
pub fn pdf(pages: &[Page]) -> Result<Vec<u8>> {
    let refs = (0..pages.len())
        .map(|i| format!("{} 0 R", 4 + i * 2))
        .collect::<Vec<_>>()
        .join(" ");
    let mut objects = vec![
        "<< /Type /Catalog /Pages 2 0 R >>".to_string(),
        format!("<< /Type /Pages /Kids [{refs}] /Count {} >>", pages.len()),
        "<< /Type /Font /Subtype /Type1 /BaseFont /Courier /Encoding /WinAnsiEncoding >>".into(),
    ];
    for page in pages {
        let mut ops = String::from("0.7 w\n");
        for item in primitives(page) {
            match item {
                Item::Text(x, y, size, s) => writeln!(
                    ops,
                    "BT /F {size} Tf {x:.2} {:.2} Td <{}> Tj ET",
                    841.89 - y,
                    encoded(&s)?
                )?,
                Item::Rule(a, b, c, d) => writeln!(
                    ops,
                    "{a:.2} {:.2} m {c:.2} {:.2} l S",
                    841.89 - b,
                    841.89 - d
                )?,
                _ => (),
            }
        }
        objects.push(format!("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595.276 841.89] /Resources << /Font << /F 3 0 R >> >> /Contents {} 0 R >>",objects.len()+2));
        objects.push(format!(
            "<< /Length {} >>\nstream\n{ops}endstream",
            ops.len()
        ))
    }
    let mut s = String::from("%PDF-1.4\n");
    let mut offsets = vec![];
    for (i, o) in objects.iter().enumerate() {
        offsets.push(s.len());
        writeln!(s, "{} 0 obj\n{o}\nendobj", i + 1)?
    }
    let start = s.len();
    let n = offsets.len() + 1;
    writeln!(s, "xref\n0 {n}\n0000000000 65535 f ")?;
    for off in offsets {
        writeln!(s, "{off:010} 00000 n ")?
    }
    writeln!(
        s,
        "trailer\n<< /Size {n} /Root 1 0 R >>\nstartxref\n{start}\n%%EOF"
    )?;
    Ok(s.into_bytes())
}
pub fn save(path: &Path, pages: &[Page]) -> Result<()> {
    use std::io::Write;
    let bytes = pdf(pages)?;
    let mut f = std::fs::File::create_new(path).context("Escolha um nome de PDF novo.")?;
    f.write_all(&bytes)?;
    f.sync_all()?;
    Ok(())
}
