use crate::model::Id;
use crate::{db::Action, model::*};
#[cfg(test)]
mod checks {
    use super::*;
    use crate::db::{self, Action};
    #[test]
    fn forms_and_split() -> Result<()> {
        let dir =
            std::env::temp_dir().join(format!("forms-{}", chrono::Local::now().timestamp_micros()));
        std::fs::create_dir(&dir)?;
        let path = dir.join("agenda.db");
        crate::trial::categories(&db::open(&path)?)?;
        let mut store = db::Store::new(&path)?;
        let data = store.run(&Action::Refresh)?.0;
        let mut form = Form::block(&data, today());
        form.name = "Estudar".into();
        form.locked = true;
        let data = store.run(&form.make(&data)?.0)?.0;
        assert!(data.blocks[0].locked);
        let mut f = Form::new(What::Split(data.blocks[0].clone()));
        f.duration = "30".into();
        let data = store.run(&f.make(&data)?.0)?.0;
        assert_eq!(data.blocks.len(), 2);
        assert_eq!(data.blocks[1].n, 30);
        let mut f = Form::new(What::Done(data.blocks[1].clone()));
        f.duration = "25".into();
        let data = store.run(&f.make(&data)?.0)?.0;
        assert_eq!(data.blocks[1].actual[0].n, 25);
        let mut f = Form::fixed(&data, today());
        f.name = "Encontro".into();
        f.start = "17:00".into();
        f.end = "18:00".into();
        f.unit = 2;
        f.duration = "2".into();
        let data = store.run(&f.make(&data)?.0)?.0;
        assert_eq!(data.series[0].upcoming(today())[1], month(today(), 2));
        let mut f = Form::task(Period::daily(today()), 2);
        f.name = "Matemática".into();
        f.duration = "1:30".into();
        f.icon = 2;
        f.flag = true;
        let data = store.run(&f.make(&data)?.0)?.0;
        assert_eq!(data.tasks[0].minutes, Some(90));
        assert!(data.tasks[0].done);
        let mut f = Form::new(What::Task(data.tasks[0].clone()));
        f.note = "Lista de exercícios".into();
        let data = store.run(&f.make(&data)?.0)?.0;
        assert_eq!(data.tasks[0].note, "Lista de exercícios");
        let data = store.run(&Action::DeleteTask(data.tasks[0].id))?.0;
        assert!(data.tasks.is_empty());
        Ok(())
    }
}
use anyhow::{ensure, Context, Result};
pub fn new_cat(data: &Data) -> Id {
    data.cats.values().find(|c| !c.archived).map_or(0, |c| c.id)
}
pub fn ok_step(data: &Data, t: i32, n: i32) -> Result<()> {
    ensure!(
        t % data.step == 0 && n % data.step == 0,
        "Use intervalos de {} min.",
        data.step
    );
    Ok(())
}
pub enum What {
    Cat(Cat),
    Transfer(Id),
    Task(Task),
    Block(Block),
    Split(Block),
    Done(Block),
    Series(Series),
}
pub const FREQUENCIES: [&str; 6] = [
    "Uma vez",
    "Só nesta data",
    "Dias",
    "Semanas",
    "Meses",
    "Anos",
];
pub const PRESETS: [i32; 7] = [1, 9, 21, 85, 31, 63, 127];
pub fn day_mask(days: &[bool; 7]) -> i32 {
    days.iter()
        .enumerate()
        .filter_map(|(i, on)| on.then_some(1 << i))
        .sum()
}
pub fn quantity(s: &str) -> Result<i32> {
    let n = s
        .trim()
        .parse::<i32>()
        .context("Informe quantas vezes por dia.")?;
    ensure!((1..=999).contains(&n), "Informe de 1 a 999 vezes por dia.");
    Ok(n)
}
pub struct Form {
    pub(crate) flexible: bool,
    pub(crate) frequency: usize,
    pub(crate) since: String,
    pub(crate) interval: String,
    pub(crate) times: String,
    pub(crate) extra: String,
    pub(crate) zone: [String; 2],
    pub(crate) offset: [usize; 2],
    pub(crate) locked: bool,
    pub what: What,
    pub name: String,
    pub(crate) cat: Id,
    pub(crate) note: String,
    pub(crate) start: String,
    pub(crate) end: String,
    pub(crate) date: String,
    pub(crate) until: String,
    pub(crate) duration: String,
    pub(crate) max: String,
    pub(crate) full: bool,
    pub(crate) flag: bool,
    pub(crate) unit: usize,
    pub(crate) icon: usize,
    pub(crate) days: [bool; 7],
    pub(crate) exdate: String,
    pub(crate) exfrom: String,
    pub(crate) exto: String,
    pub(crate) cancel: bool,
    pub(crate) err: String,
}
impl Form {
    pub fn new_category() -> Self {
        Self::new(What::Cat(Cat {
            color: "#147466".into(),
            ..Default::default()
        }))
    }
    pub fn new(what: What) -> Self {
        let mut f = Form {
            flexible: false,
            frequency: 0,
            since: String::new(),
            interval: "1".into(),
            times: "1".into(),
            extra: String::new(),
            zone: [String::new(), String::new()],
            offset: [0, 0],
            locked: false,
            what,
            name: String::new(),
            cat: 0,
            note: String::new(),
            start: String::new(),
            end: String::new(),
            date: String::new(),
            until: String::new(),
            duration: String::new(),
            max: String::new(),
            full: false,
            flag: false,
            unit: 1,
            icon: 0,
            days: [false; 7],
            exdate: String::new(),
            exfrom: String::new(),
            exto: String::new(),
            cancel: true,
            err: String::new(),
        };
        match &f.what {
            What::Cat(c) => {
                f.name = c.name.clone();
                f.flag = c.archived;
                f.start = c.from.map(clock).unwrap_or_default();
                f.end = c.to.map(clock).unwrap_or_default();
                f.duration = c.min.map(|n| n.to_string()).unwrap_or_default();
                f.max = c.max.map(|n| n.to_string()).unwrap_or_default();
            }
            What::Transfer(_) => (),
            What::Task(t) => {
                f.name = t.title.clone();
                f.cat = t.cat;
                f.note = t.note.clone();
                f.icon = t.icon;
                f.duration = t.minutes.map(|n| n.to_string()).unwrap_or_default();
                f.date = t.day.map(date).unwrap_or_default();
                f.flag = t.done;
                let start = t.day.unwrap_or_else(|| {
                    if t.p.contains(today()) {
                        today()
                    } else {
                        t.p.start
                    }
                });
                f.since = date(start);
                f.days[weekday(start) as usize] = true;
                if let Some(r) = &t.rule {
                    let c = &r.calendar;
                    f.since = date(c.start);
                    f.until = c.end.map(date).unwrap_or_default();
                    f.times = r.goal.to_string();
                    f.frequency = if c.end == Some(c.start) && c.unit == 0 {
                        1
                    } else {
                        c.unit + 2
                    };
                    f.interval = c.every.to_string();
                    f.days = std::array::from_fn(|i| c.mask & (1 << i) != 0);
                }
            }
            What::Series(s) => {
                f.cat = s.cat;
                f.name = s.title.clone();
                f.unit = s.unit;
                f.flexible = s.flexible.is_some();
                f.times = s.daily_count().to_string();
                f.extra = s
                    .extra
                    .iter()
                    .copied()
                    .map(clock)
                    .collect::<Vec<_>>()
                    .join(", ");
                f.duration = s.every.to_string();
                f.flag = s.id > 0 && s.start < today();
                f.date = date(if f.flag { today() } else { s.start });
                f.until = s.end.map(date).unwrap_or_default();
                f.start = clock(s.t);
                f.end = clock((s.t + s.n) % 1440);
                f.full = s.n == 1440;
                f.days = std::array::from_fn(|i| s.mask & (1 << i) != 0);
                f.exdate = f.date.clone();
                f.exfrom = f.start.clone();
                f.exto = f.end.clone();
            }
            What::Block(b) | What::Done(b) | What::Split(b) => {
                f.locked = b.locked;
                f.name = b.name.clone();
                f.note = b.note.clone();
                f.cat = b.cat;
                f.date = date(b.d);
                f.start = clock(b.t);
                f.end = clock((b.t + b.n) % 1440);
                f.full = b.n == 1440;
                f.duration = if matches!(&f.what, What::Split(_)) {
                    (b.n / 2).to_string()
                } else if b.done() {
                    b.actual.iter().map(|r| r.n).sum::<i32>().to_string()
                } else {
                    b.n.to_string()
                };
            }
        }
        if let What::Done(b) = &f.what {
            let local = crate::zones::local_name();
            let z = b
                .actual
                .first()
                .and_then(|v| v.zone.clone())
                .unwrap_or(local);
            f.zone = [z.clone(), z];
            f.until = date(day(b.d, (b.t + b.n) / 1440));
            if let (Some(a), Some(b)) = (
                b.actual.first().and_then(|x| x.from.as_ref()),
                b.actual.last().and_then(|x| x.to.as_ref()),
            ) {
                let read = |x: &str| {
                    chrono::DateTime::parse_from_rfc3339(x)
                        .or_else(|_| chrono::DateTime::parse_from_str(x, "%Y-%m-%dT%H:%M%:z"))
                };
                if let (Ok(a), Ok(b)) = (read(a), read(b)) {
                    f.flag = true;
                    f.date = date(a.date_naive());
                    f.until = date(b.date_naive());
                    f.start = a.format("%H:%M").to_string();
                    f.end = b.format("%H:%M").to_string();
                }
            }
        }
        f
    }
    pub fn fixed(data: &Data, d: Day) -> Self {
        Self::new(What::Series(Series {
            flexible: None,
            extra: vec![],
            id: 0,
            cat: new_cat(data),
            title: String::new(),
            mask: 31,
            t: 480,
            n: 60,
            start: d,
            end: None,
            unit: 1,
            every: 1,
            base: d,
            exceptions: Map::new(),
        }))
    }
    pub fn block(data: &Data, d: Day) -> Self {
        let mut t = 480;
        let list = data.projected(Period::daily(d));
        for i in (0..1440 / data.step).map(|i| (480 + i * data.step) % 1440) {
            if i + 60 <= 1440
                && list
                    .iter()
                    .all(|b| b.pos(d) >= i + 60 || b.pos(d) + b.n <= i)
            {
                t = i;
                break;
            }
        }
        Self::new(What::Block(Block::new(new_cat(data), d, t, 60)))
    }
    pub fn task(p: Period, cat: Id) -> Self {
        Self::new(What::Task(Task {
            rule: None,
            id: 0,
            p,
            cat,
            title: String::new(),
            note: String::new(),
            day: (p.kind == 0).then_some(p.start),
            minutes: None,
            icon: 0,
            done: false,
        }))
    }
    pub fn fixed_times(&self, data: &Data, t: i32, n: i32) -> Result<Vec<i32>> {
        let count = quantity(&self.times)?;
        ensure!(
            count == 1 || !self.full,
            "Um compromisso de dia completo só cabe uma vez por dia."
        );
        if count == 1 {
            return Ok(vec![]);
        }
        let extra = if self.extra.trim().is_empty() {
            let step = ((1440 - t) / count / data.step) * data.step;
            ensure!(
                step >= n,
                "Não cabem tantos horários. Antecipe o início ou reduza a duração."
            );
            (1..count).map(|i| t + i * step).collect::<Vec<_>>()
        } else {
            self.extra
                .split([',', ';'])
                .map(|s| minute(s.trim()))
                .collect::<Result<Vec<_>>>()?
        };
        ensure!(
            extra.len() + 1 == count as usize,
            "Informe mais {} horário(s) ou deixe o campo vazio para distribuir.",
            count - 1
        );
        let mut last = t;
        for &slot in &extra {
            ensure!(
                slot >= last + n,
                "Os horários devem estar em ordem, sem sobreposição."
            );
            if !matches!(&self.what, What::Series(s) if s.extra.contains(&slot) && s.n==n) {
                ok_step(data, slot, n)?
            }
            last = slot;
        }
        Ok(extra)
    }
    pub(crate) fn make(&self, data: &Data) -> Result<(Action, Option<String>)> {
        let mut confirm = None;
        let opt = |s: &str| {
            if s.trim().is_empty() {
                Ok(None)
            } else {
                number(s).map(Some)
            }
        };
        let dateopt = |s: &str| {
            if s.trim().is_empty() {
                Ok(None)
            } else {
                parse_day(s).map(Some)
            }
        };
        let action = match &self.what {
            What::Transfer(id) => {
                ensure!(self.cat > 0 && self.cat != *id, "Escolha outra categoria.");
                confirm = Some(format!(
                    "Transferir todos os vínculos para {} e excluir {}?",
                    data.cat(self.cat),
                    data.cat(*id)
                ));
                Action::RemoveCat(*id, Some(self.cat))
            }
            What::Cat(c) => {
                let mut c = c.clone();
                c.name = self.name.trim().into();
                c.archived = self.flag;
                c.min = opt(&self.duration)?;
                c.max = opt(&self.max)?;
                ensure!(
                    c.min.unwrap_or(1) > 0
                        && c.min.unwrap_or(1) <= c.max.unwrap_or(1440)
                        && c.max.unwrap_or(1440) <= 1440,
                    "Confira os limites de duração."
                );
                if self.start.is_empty() && self.end.is_empty() {
                    c.from = None;
                    c.to = None
                } else {
                    c.from = Some(minute(&self.start)?);
                    c.to = Some(minute(&self.end)?);
                    ensure!(c.from != c.to, "Escolha uma janela válida.");
                }
                Action::Category(c)
            }
            What::Task(t) => {
                let mut t = t.clone();
                t.cat = self.cat;
                t.title = self.name.clone();
                t.note = self.note.clone();
                t.icon = self.icon;
                t.minutes = opt(&self.duration)?;
                if self.frequency == 0 {
                    t.day = dateopt(&self.date)?;
                    t.done = self.flag;
                    t.rule = None;
                } else {
                    ensure!(self.frequency < FREQUENCIES.len(), "Escolha a frequência.");
                    let start = parse_day(&self.since)?;
                    let unit = self.frequency.saturating_sub(2);
                    let every = if self.frequency == 1 {
                        1
                    } else {
                        self.interval
                            .trim()
                            .parse::<i32>()
                            .context("Informe um intervalo inteiro de 1 a 9999.")?
                    };
                    let end = if self.frequency == 1 {
                        Some(start)
                    } else {
                        dateopt(&self.until)?
                    };
                    let mask = if unit == 1 { day_mask(&self.days) } else { 127 };
                    ensure!(mask > 0, "Escolha pelo menos um dia da semana.");
                    let old = t.rule.as_ref();
                    let base = old
                        .filter(|r| {
                            r.calendar.start == start
                                && r.calendar.unit == unit
                                && r.calendar.every == every
                        })
                        .map(|r| r.calendar.base)
                        .unwrap_or_else(|| {
                            if unit == 1 {
                                week(start, data.week)
                            } else {
                                start
                            }
                        });
                    let mut rule = TaskRule {
                        calendar: Calendar {
                            start,
                            end,
                            base,
                            unit,
                            every,
                            mask,
                        },
                        goal: quantity(&self.times)?,
                        counts: old.map(|r| r.counts.clone()).unwrap_or_default(),
                    };
                    if t.done && old.is_none() {
                        rule.counts.insert(t.day.unwrap_or(start), 1);
                    }
                    rule.validate()?;
                    t.rule = Some(rule);
                    t.done = false;
                }
                Action::Task(t)
            }
            What::Split(b) => {
                let n = number(&self.duration)?;
                ensure!(
                    n > 0 && n < b.n && !b.protected(),
                    "Escolha uma duração menor que o bloco."
                );
                let mut a = b.clone();
                a.n = n;
                a.edited = true;
                let mut z = b.clone();
                z.d = day(b.d, (b.t + n) / 1440);
                z.t = (b.t + n) % 1440;
                z.n -= n;
                z.id = 0;
                z.edited = true;
                z.origin = "MANUAL".into();
                ok_step(data, z.t, z.n)?;
                Action::Blocks {
                    delete: vec![],
                    save: vec![a, z],
                    reserve: false,
                    clear: None,
                }
            }
            What::Done(b) => {
                let mut b = b.clone();
                if b.done() {
                    confirm = Some("Substituir o tempo realizado registrado anteriormente?".into())
                }
                if self.flag {
                    let a = crate::zones::resolve(
                        parse_day(&self.date)?,
                        minute(&self.start)?,
                        &self.zone[0],
                        self.offset[0],
                    )?;
                    let z = crate::zones::resolve(
                        parse_day(&self.until)?,
                        minute(&self.end)?,
                        &self.zone[1],
                        self.offset[1],
                    )?;
                    b.actual = crate::zones::parts(a, z, &self.zone[0])?
                } else {
                    b.inform(number(&self.duration)?)
                }
                Action::save(b)
            }
            What::Block(b) => {
                let mut x = b.clone();
                let (t, n) = hours(&self.start, &self.end, self.full)?;
                x.d = parse_day(&self.date)?;
                if b.id == 0 || b.t != t || b.n != n {
                    ok_step(data, t, n)?
                }
                ensure!(self.cat > 0, "Escolha uma categoria.");
                x.t = t;
                x.n = n;
                x.cat = self.cat;
                x.name = self.name.clone();
                x.note = self.note.clone();
                x.locked = self.locked;
                x.edited = true;
                if b.done() {
                    confirm = Some("Ajustar o planejamento mantendo o tempo realizado?".into())
                }
                Action::save(x)
            }
            What::Series(s) => {
                let mut x = s.clone();
                let active = s.id > 0 && s.start < today();
                let keep = active && self.flag;
                let d = if keep {
                    today()
                } else if self.date.trim().is_empty() {
                    if active {
                        today()
                    } else {
                        s.start
                    }
                } else {
                    parse_day(&self.date)?
                };
                ensure!(
                    !active || d >= today(),
                    "A série anterior ficará preservada até ontem."
                );
                let every: i32 = self
                    .duration
                    .trim()
                    .parse()
                    .context("Informe um intervalo inteiro de 1 a 9999.")?;
                x.start = d;
                x.end = dateopt(&self.until)?;
                x.unit = self.unit;
                x.every = every;
                if !(keep && s.unit == x.unit && s.every == every) {
                    x.base = if x.unit == 1 && every > 1 {
                        week(d, data.week)
                    } else {
                        d
                    }
                }
                x.mask = if x.unit != 1 {
                    127
                } else {
                    (0..7).filter(|i| self.days[*i]).map(|i| 1 << i).sum()
                };
                if self.flexible
                    || (!self.full && self.start.trim().is_empty() && self.end.trim().is_empty())
                {
                    x.flexible = Some(DailyGoal {
                        goal: quantity(&self.times)?,
                        counts: Map::new(),
                    });
                    x.extra.clear();
                } else {
                    ensure!(
                        !self.start.trim().is_empty() && (self.full || !self.end.trim().is_empty()),
                        "Preencha início e fim ou escolha Sem horário."
                    );
                    let (t, n) = hours(&self.start, &self.end, self.full)?;
                    if s.id == 0 || s.flexible.is_some() || s.t != t || s.n != n {
                        ok_step(data, t, n)?
                    }
                    x.flexible = None;
                    x.t = t;
                    x.n = n;
                    x.extra = self.fixed_times(data, t, n)?;
                }
                ensure!(self.cat > 0, "Crie uma categoria para o compromisso.");
                x.title = self.name.trim().into();
                x.cat = self.cat;
                if active {
                    x.exceptions.retain(|day, _| *day >= today())
                }
                if s.id == 0 && !x.extra.is_empty() {
                    confirm = Some(format!(
                        "Salvar {}? Horários previstos · {}",
                        x.summary(),
                        x.hours_label()
                    ));
                }
                if s.id > 0 {
                    confirm=Some("Substituir a programação futura desta série? As ocorrências concluídas ficam protegidas.".into())
                }
                x.validate()?;
                Action::SaveSeries(x)
            }
        };
        Ok((action, confirm))
    }

    pub fn title(&self) -> &'static str {
        match &self.what {
            What::Series(_) => "Compromisso fixo",
            What::Done(_) => "Registrar realização",
            What::Block(_) => "Bloco de horário",
            What::Split(_) => "Dividir bloco",
            What::Task(_) => "Tarefa",
            What::Transfer(_) => "Transferir vínculos",
            What::Cat(_) => "Categoria",
        }
    }
}
