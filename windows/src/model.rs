use anyhow::{ensure, Context, Result};
pub use chrono::NaiveDate as Day;
use chrono::{Datelike, Duration, Local, Months, Timelike};
pub use std::collections::{BTreeMap as Map, BTreeSet as Set};
pub type Id = i64;
pub type Quotas = Map<Id, i32>;
pub const DAYS: [&str; 7] = ["Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom"];
pub const MONTHS: [&str; 12] = [
    "Janeiro",
    "Fevereiro",
    "Março",
    "Abril",
    "Maio",
    "Junho",
    "Julho",
    "Agosto",
    "Setembro",
    "Outubro",
    "Novembro",
    "Dezembro",
];
pub const TYPES: [&str; 3] = ["DIA", "SEMANA", "MES"];
pub const UNITS: [&str; 4] = ["DIA", "SEMANA", "MES", "ANO"];
pub const ICONS: [(&str, &str); 6] = [
    ("NENHUM", ""),
    ("DESTAQUE", "[*]"),
    ("PRIORIDADE", "[!]"),
    ("ACAO", "[>]"),
    ("CONTATO", "[@]"),
    ("EXTRA", "[+]"),
];
pub fn today() -> Day {
    Local::now().date_naive()
}
pub fn day(d: Day, n: i32) -> Day {
    d + Duration::days(n as i64)
}
pub fn first(d: Day) -> Day {
    d.with_day(1).unwrap()
}
pub fn month(d: Day, n: i32) -> Day {
    if n < 0 {
        d - Months::new(n.unsigned_abs())
    } else {
        d + Months::new(n as u32)
    }
}
pub fn weekday(d: Day) -> i32 {
    d.weekday().num_days_from_monday() as i32
}
pub fn week(d: Day, start: i32) -> Day {
    day(d, -(weekday(d) + 1 - start).rem_euclid(7))
}
pub fn date(d: Day) -> String {
    d.format("%d/%m/%Y").to_string()
}
pub fn parse_day(t: &str) -> Result<Day> {
    let d =
        Day::parse_from_str(t.trim(), "%d/%m/%Y").context("Use uma data válida em dd/mm/aaaa.")?;
    ensure!((1..=9999).contains(&d.year()), "Ano inválido.");
    Ok(d)
}
pub fn clock(m: i32) -> String {
    format!("{:02}:{:02}", m / 60, m % 60)
}
pub fn hm(m: i32) -> String {
    let n = m.abs();
    format!(
        "{}{}",
        if m < 0 { "−" } else { "" },
        if n < 60 {
            format!("{n} min")
        } else if n % 60 == 0 {
            format!("{}h", n / 60)
        } else {
            format!("{}h{:02}", n / 60, n % 60)
        }
    )
}
pub fn number(s: &str) -> Result<i32> {
    let t = s.trim();
    let err = "Informe a duração em minutos ou h:mm.";
    let n = if let Some((h, m)) = t.split_once(':') {
        let m0: i32 = m.parse().context(err)?;
        let h: i32 = h.parse().context(err)?;
        ensure!(
            m.len() == 2 && (0..60).contains(&m0) && (0..=999).contains(&h),
            "{err}"
        );
        h * 60 + m0
    } else {
        t.parse().context(err)?
    };
    ensure!((0..=9999999).contains(&n), "{err}");
    Ok(n)
}
pub fn minute(s: &str) -> Result<i32> {
    let n = number(s)?;
    ensure!(
        s.contains(':') && n < 1440,
        "Informe um horário entre 00:00 e 23:59."
    );
    Ok(n)
}
pub fn hours(a: &str, b: &str, full: bool) -> Result<(i32, i32)> {
    let t = minute(a)?;
    let n = if full {
        1440
    } else {
        (minute(b)? - t).rem_euclid(1440)
    };
    ensure!(
        n > 0,
        "Os horários são iguais. Se necessário, marque Dia completo."
    );
    Ok((t, n))
}
pub fn range(t: i32, n: i32) -> String {
    format!(
        "{} – {}{}",
        clock(t),
        clock((t + n) % 1440),
        if t + n >= 1440 { " +1" } else { "" }
    )
}
#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Debug)]
pub struct Period {
    pub kind: usize,
    pub start: Day,
}
impl Period {
    pub fn new(k: usize, d: Day, w: i32) -> Self {
        Self {
            kind: k,
            start: match k {
                1 => week(d, w),
                2 => first(d),
                _ => d,
            },
        }
    }
    pub fn daily(d: Day) -> Self {
        Self { kind: 0, start: d }
    }
    pub fn end(self) -> Day {
        match self.kind {
            1 => day(self.start, 7),
            2 => month(self.start, 1),
            _ => day(self.start, 1),
        }
    }
    pub fn days(self) -> i32 {
        (self.end() - self.start).num_days() as i32
    }
    pub fn cap(self) -> i32 {
        1440 * self.days()
    }
    pub fn contains(self, d: Day) -> bool {
        self.start <= d && d < self.end()
    }
    pub fn name(self) -> String {
        let d = self.start;
        match self.kind {
            0 => format!("{}, {}", DAYS[weekday(d) as usize], date(d)),
            1 => format!("{} – {}", date(d), date(day(self.end(), -1))),
            _ => format!("{} de {}", MONTHS[d.month0() as usize], d.year()),
        }
    }
}
#[derive(Clone, Default, Debug)]
pub struct Cat {
    pub id: Id,
    pub name: String,
    pub color: String,
    pub archived: bool,
    pub from: Option<i32>,
    pub to: Option<i32>,
    pub min: Option<i32>,
    pub max: Option<i32>,
}
impl Cat {
    pub fn preferred(&self, m: i32) -> bool {
        match (self.from, self.to) {
            (Some(a), Some(b)) => {
                if a < b {
                    a <= m && m < b
                } else {
                    m >= a || m < b
                }
            }
            _ => true,
        }
    }
}
#[derive(Clone, Debug)]
pub struct Task {
    pub id: Id,
    pub p: Period,
    pub cat: Id,
    pub day: Option<Day>,
    pub title: String,
    pub note: String,
    pub icon: usize,
    pub minutes: Option<i32>,
    pub done: bool,
}
#[derive(Clone, Debug, PartialEq)]
pub struct Part {
    pub d: Day,
    pub n: i32,
    pub from: Option<String>,
    pub to: Option<String>,
    pub zone: Option<String>,
}
#[derive(Clone, Debug, PartialEq)]
pub struct Block {
    pub id: Id,
    pub cat: Id,
    pub d: Day,
    pub t: i32,
    pub n: i32,
    pub name: String,
    pub note: String,
    pub origin: String,
    pub fixed: Option<Id>,
    pub edited: bool,
    pub locked: bool,
    pub actual: Vec<Part>,
}
impl Block {
    pub fn new(cat: Id, d: Day, t: i32, n: i32) -> Self {
        Self {
            id: 0,
            cat,
            d,
            t,
            n,
            name: String::new(),
            note: String::new(),
            origin: "MANUAL".into(),
            fixed: None,
            edited: false,
            locked: false,
            actual: vec![],
        }
    }
    pub fn done(&self) -> bool {
        !self.actual.is_empty()
    }
    pub fn protected(&self) -> bool {
        self.fixed.is_some() || self.done()
    }
    pub fn pos(&self, d: Day) -> i32 {
        (self.d - d).num_days().clamp(-32000, 32000) as i32 * 1440 + self.t
    }
    pub fn minutes(&self, p: Period) -> i32 {
        let a = self.pos(p.start);
        ((a + self.n).min(p.cap()) - a.max(0)).max(0)
    }
    pub fn actual_minutes(&self, p: Period) -> i32 {
        self.actual
            .iter()
            .filter(|r| p.contains(r.d))
            .map(|r| r.n)
            .sum()
    }
    pub fn inform(&mut self, n: i32) {
        let cut = self.n.min(1440 - self.t);
        let a = ((n as i64 * cut as i64 + self.n as i64 / 2) / self.n as i64) as i32;
        let part = |d, n| Part {
            d,
            n,
            from: None,
            to: None,
            zone: None,
        };
        self.actual = vec![part(self.d, a)];
        if cut < self.n {
            self.actual.push(part(day(self.d, 1), n - a))
        }
    }
}

pub type Exceptions = Map<Day, Option<(i32, i32)>>;
#[derive(Clone, Debug)]
pub struct Series {
    pub id: Id,
    pub cat: Id,
    pub title: String,
    pub mask: i32,
    pub t: i32,
    pub n: i32,
    pub start: Day,
    pub end: Option<Day>,
    pub unit: usize,
    pub every: i32,
    pub base: Day,
    pub exceptions: Exceptions,
}
impl Series {
    pub fn next(&self, from: Day) -> Option<Day> {
        let d = self.start.max(from);
        if d.year() > 9999 || self.end.is_some_and(|x| d > x) {
            return None;
        }
        let dist = (d - self.base).num_days() as i32;
        let result = match self.unit {
            0 => day(d, (-dist).rem_euclid(self.every)),
            1 => {
                let cycle = self.every * 7;
                let mut pos = dist.rem_euclid(cycle);
                let mut at = d;
                if pos >= 7 {
                    at = day(d, cycle - pos);
                    pos = 0
                }
                let off = (0..7).find(|x| self.mask & (1 << ((weekday(at) + x) % 7)) != 0)?;
                day(at, off + if pos + off >= 7 { cycle - 7 } else { 0 })
            }
            _ => {
                let step = self.every * if self.unit == 3 { 12 } else { 1 };
                let delta = (d.year() - self.base.year()) * 12 + d.month() as i32
                    - self.base.month() as i32;
                let n = delta / step * step;
                let x = month(self.base, n);
                if x < d {
                    month(self.base, n + step)
                } else {
                    x
                }
            }
        };
        (result.year() <= 9999 && self.end.is_none_or(|x| result <= x)).then_some(result)
    }
    pub fn on(&self, d: Day) -> Option<(i32, i32)> {
        if self.next(d) != Some(d) {
            return None;
        }
        self.exceptions
            .get(&d)
            .copied()
            .unwrap_or(Some((self.t, self.n)))
    }
    pub fn upcoming(&self, mut d: Day) -> Vec<Day> {
        let mut v = vec![];
        while let Some(a) = self.next(d) {
            if self.on(a).is_some() {
                v.push(a);
                if v.len() == 3 {
                    break;
                }
            }
            d = day(a, 1)
        }
        v
    }
    pub fn block(&self, d: Day) -> Option<Block> {
        let (t, n) = self.on(d)?;
        let mut b = Block::new(self.cat, d, t, n);
        b.name = self.title.clone();
        b.origin = "FIXO".into();
        b.fixed = Some(self.id);
        Some(b)
    }
    pub fn validate(&self) -> Result<()> {
        ensure!(
            self.base <= self.start
                && self.end.is_none_or(|x| x >= self.start)
                && self.mask > 0
                && self.mask <= 127
                && !self.title.trim().is_empty()
                && (1..=9999).contains(&self.every)
                && self.unit < 4,
            "Confira nome, dias, vigência e intervalo do compromisso."
        );
        for &d in self.exceptions.keys() {
            ensure!(
                self.next(d) == Some(d),
                "A exceção de {} está fora da série.",
                date(d)
            );
        }
        Ok(())
    }
    pub fn conflict(&self, b: &Self, same: bool) -> Option<Day> {
        let mut result = None;
        for diff in -1..=1 {
            if same && diff <= 0 {
                continue;
            }
            let overlap =
                |t: i32, n: i32, u: i32, k: i32| t < u + k + 1440 * diff && u + 1440 * diff < t + n;
            let mut dates: Set<_> = self
                .exceptions
                .keys()
                .copied()
                .chain(b.exceptions.keys().map(|d| day(*d, -diff)))
                .collect();
            if overlap(self.t, self.n, b.t, b.n) {
                let mut x = self.start.max(day(b.start, -diff));
                let cycle = |s: &Series| match s.unit {
                    0 => s.every,
                    1 => s.every * 7,
                    _ => 0,
                };
                let limit = (cycle(self) as i64 * cycle(b) as i64).min(3660000) as i32;
                let mut until = day(x, limit);
                while let Some(left) = self.next(x) {
                    if limit > 0 && left >= until {
                        break;
                    }
                    let Some(right) = b.next(day(left, diff)) else {
                        break;
                    };
                    x = day(right, -diff);
                    if x == left {
                        if dates.insert(x) {
                            break;
                        }
                        x = day(x, 1);
                        until = day(x, limit)
                    }
                }
            }
            for x in dates {
                let y = day(x, diff);
                if let (Some((t, n)), Some((u, k))) = (self.on(x), b.on(y)) {
                    if overlap(t, n, u, k) {
                        let d = x.max(y);
                        result = Some(result.unwrap_or(d).min(d));
                        break;
                    }
                }
            }
        }
        result
    }
}
#[derive(Clone, Debug)]
pub struct Data {
    pub step: i32,
    pub week: i32,
    pub cats: Map<Id, Cat>,
    pub plans: Map<Period, Quotas>,
    pub series: Vec<Series>,
    pub blocks: Vec<Block>,
    pub tasks: Vec<Task>,
    pub notes: Map<Day, String>,
    pub gaps: Vec<(Day, i32, i32)>,
}
impl Data {
    pub fn cat(&self, id: Id) -> &str {
        self.cats
            .get(&id)
            .map(|c| c.name.as_str())
            .unwrap_or("Tarefas avulsas")
    }
    pub fn projected(&self, p: Period) -> Vec<Block> {
        let mut v: Vec<_> = self
            .blocks
            .iter()
            .filter(|b| b.minutes(p) > 0)
            .cloned()
            .collect();
        let saved: Set<_> = v
            .iter()
            .filter_map(|b| b.fixed.map(|id| (id, b.d)))
            .collect();
        let mut id = 0;
        for s in &self.series {
            for i in -1..p.days() {
                let d = day(p.start, i);
                if saved.contains(&(s.id, d)) {
                    continue;
                }
                if let Some(mut b) = s.block(d) {
                    if b.minutes(p) > 0 {
                        id -= 1;
                        b.id = id;
                        v.push(b)
                    }
                }
            }
        }
        v.sort_by_key(|b| (b.d, b.t, b.id));
        v
    }
    pub fn totals(&self, p: Period, blocks: &[Block]) -> Map<Id, (i32, i32)> {
        let mut v = Map::new();
        for b in blocks {
            v.entry(b.cat).or_insert((0, 0)).0 += b.minutes(p)
        }
        for b in &self.blocks {
            v.entry(b.cat).or_insert((0, 0)).1 += b.actual_minutes(p)
        }
        v
    }
    pub fn validate_series(&self) -> Result<()> {
        for (i, s) in self.series.iter().enumerate() {
            s.validate()?;
            for (j, b) in self.series[..=i].iter().enumerate() {
                if let Some(d) = s.conflict(b, i == j) {
                    anyhow::bail!("Conflito entre {} e {} em {}.", s.title, b.title, date(d));
                }
            }
        }
        Ok(())
    }
}
pub fn now_minutes() -> i32 {
    let t = Local::now();
    (t.hour() * 60 + t.minute()) as i32
}
