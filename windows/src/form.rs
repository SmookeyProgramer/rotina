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
        let mut store = db::Store::new(&dir.join("agenda.db"))?;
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
pub struct Form {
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
    pub fn new(what: What) -> Self {
        let mut f = Form {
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
            }
            What::Series(s) => {
                f.cat = s.cat;
                f.name = s.title.clone();
                f.unit = s.unit;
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
                t.day = dateopt(&self.date)?;
                t.done = self.flag;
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
                let (t, n) = hours(&self.start, &self.end, self.full)?;
                if s.id == 0 || s.t != t || s.n != n {
                    ok_step(data, t, n)?
                }
                x.t = t;
                x.n = n;
                x.title = self.name.trim().into();
                x.cat = self.cat;
                if active {
                    x.exceptions.retain(|day, _| *day >= today())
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
