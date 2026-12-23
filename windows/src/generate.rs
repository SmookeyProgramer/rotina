use crate::{db::Action, model::*};
use anyhow::{ensure, Result};
use std::cmp::Reverse;
#[derive(Clone)]
pub struct Proposal {
    pub blocks: Vec<Block>,
    pub warnings: Vec<String>,
    pub quota: Quotas,
    pub free: i32,
    pub action: Action,
}
// As metas do próprio período têm prioridade. Sem elas, cada data usa apenas o
// organograma que a contém. Uma meta diária nunca vira uma repetição implícita.
fn scheduled(data: &Data, p: Period) -> Quotas {
    let mut q = data.plans.get(&p).cloned().unwrap_or_default();
    if let Some(refs) = data.references.get(&p) {
        q.retain(|id, _| !refs.contains(id));
    }
    q
}
pub fn quotas(data: &Data, p: Period, warnings: &mut Vec<String>) -> Result<Quotas> {
    if p.kind == 0 && data.days_off.contains(&p.start) {
        return Ok(Quotas::new());
    }
    if data.plans.contains_key(&p) {
        return Ok(scheduled(data, p));
    }
    if p.kind != 0 {
        return Ok(Quotas::new());
    }
    for k in [1, 2] {
        let source = Period::new(k, p.start, data.week);
        if !data.plans.contains_key(&source) {
            continue;
        }
        let base = scheduled(data, source);
        if base.is_empty() {
            return Ok(base);
        }
        let days = data.options(source).active(source);
        if days == 0 {
            return Ok(Quotas::new());
        }
        let msg = format!(
            "Média do organograma {} em {} dia(s) selecionado(s).",
            if k == 1 { "semanal" } else { "mensal" },
            days
        );
        if !warnings.contains(&msg) {
            warnings.push(msg);
        }
        let unit = days * data.step;
        let mut q: Quotas = base
            .iter()
            .map(|(&id, &n)| (id, n / unit * data.step))
            .collect();
        let mut rest: Vec<_> = base
            .iter()
            .map(|(&id, &n)| (Reverse(n % unit), id))
            .collect();
        rest.sort();
        let extra = base.values().map(|n| n % unit).sum::<i32>() / unit;
        for (_, id) in rest.into_iter().take(extra as usize) {
            q.entry(id).and_modify(|n| *n += data.step);
        }
        return Ok(q);
    }
    Ok(Quotas::new())
}
impl Proposal {
    pub fn confirmation(&self) -> String {
        let Action::Blocks { delete, clear, .. } = &self.action else {
            return String::new();
        };
        let mut message = if clear.is_some() {
            "Gerar do zero e substituir também edições, travas e reservas?".to_owned()
        } else {
            "Aplicar a simulação? Fixos, tarefas, blocos manuais e concluídos serão mantidos."
                .to_owned()
        };
        if !delete.is_empty() {
            message.push_str(&format!(
                " Serão removidos ou substituídos {} blocos.",
                delete.len()
            ));
        }
        message
    }
}
pub fn without_time(data: &Data, p: Period) -> Vec<String> {
    let label = |d: Option<Day>, title: &str, done: i32, goal: i32| {
        let prefix = if p.kind == 0 {
            String::new()
        } else {
            d.map(|v| format!("{} · ", date(v)))
                .unwrap_or_else(|| "Sem data · ".into())
        };
        format!("{prefix}{title} · {done} de {goal}")
    };
    data.flexible(p)
        .into_iter()
        .map(|e| {
            label(
                Some(e.day),
                &format!("Fixo · {}", e.series.title),
                e.done,
                e.goal,
            )
        })
        .chain(
            data.checklist(p)
                .into_iter()
                .map(|e| label(e.day, &e.task.title, e.done, e.goal)),
        )
        .collect()
}
fn mark(b: &Block, p: Period, g: i32, taken: &mut [i64], loads: &mut Map<Id, Vec<i32>>) {
    let mut a = b.pos(p.start).max(0);
    let z = (b.pos(p.start) + b.n).min(p.cap());
    if a >= z {
        return;
    }
    taken[(a / g) as usize..((z + g - 1) / g) as usize].fill(if b.id < 0 && b.fixed.is_none() {
        b.cat
    } else {
        -1
    });
    if b.cat > 0 {
        let load = loads.get_mut(&b.cat).unwrap();
        while a < z {
            let stop = z.min((a / 1440 + 1) * 1440);
            load[(a / 1440) as usize] += stop - a;
            a = stop;
        }
    }
}
pub fn generate(data: &Data, p: Period, reset: bool) -> Result<Proposal> {
    generate_mode(data, p, reset, false)
}
pub fn generate_mode(data: &Data, p: Period, reset: bool, only: bool) -> Result<Proposal> {
    let reset = reset && !only;
    let mut warnings = vec![];
    let mut q = Quotas::new();
    let g = data.step;
    let per = (1440 / g) as usize;
    let days = p.days() as usize;
    let mut taken = vec![0_i64; days * per];
    let mut loads: Map<_, _> = data.cats.keys().map(|&id| (id, vec![0; days])).collect();
    let mut blocks = vec![];
    let mut delete = vec![];
    for b in data.projected(p) {
        let edge = b.d < p.start || b.pos(p.start) + b.n > p.cap();
        if !edge && !b.protected() && (reset || (!b.edited && !b.locked && b.origin == "GERADO")) {
            delete.push(b.id);
            continue;
        }
        if edge {
            warnings.push(format!(
                "{} atravessa o limite do período.",
                data.cat(b.cat)
            ))
        }
        if let Some(id) = b.fixed {
            ensure!(
                data.series
                    .iter()
                    .any(|s| s.id == id && s.times(b.d).any(|h| h == (b.t, b.n)) && s.cat == b.cat),
                "Ocorrência divergente em {}.",
                date(b.d)
            );
        }
        if let Some(prev) = blocks.last() {
            let prev: &Block = prev;
            ensure!(
                prev.pos(b.d) + prev.n <= b.t,
                "Conflito em {}. Confira os blocos e fixos.",
                date(b.d)
            );
        }
        mark(&b, p, g, &mut taken, &mut loads);
        blocks.push(b);
    }
    if !reset {
        for &(d, t, z) in &data.gaps {
            if p.contains(d) {
                let gap = Block::new(0, d, t, z - t);
                let a = gap.pos(p.start);
                if taken[(a / g) as usize..((a + gap.n + g - 1) / g) as usize]
                    .iter()
                    .any(|x| *x != 0)
                {
                    warnings.push(format!("Reserva ocupada em {}.", date(d)))
                }
                mark(&gap, p, g, &mut taken, &mut loads)
            }
        }
    }
    let options = data.options(p);
    for &i in &options.off {
        for x in &mut taken[i as usize * per..(i as usize + 1) * per] {
            if *x == 0 {
                *x = -2;
            }
        }
    }
    let mut batches = vec![];
    if !only && options.active(p) > 0 {
        if p.kind == 0 || data.plans.contains_key(&p) {
            batches.push((0, days, quotas(data, p, &mut warnings)?));
        } else {
            for i in 0..days {
                let daily = Period::daily(day(p.start, i as i32));
                let part = quotas(data, daily, &mut warnings)?;
                if !part.is_empty() {
                    batches.push((i, i + 1, part));
                }
            }
        }
    }
    if !options.off.is_empty() && !only {
        warnings.push(format!(
            "Dias sem cotas · {}",
            options
                .off
                .iter()
                .map(|i| date(day(p.start, *i)))
                .collect::<Vec<_>>()
                .join(", ")
        ));
    }
    for (first, last, part) in batches {
        for (&id, &n) in &part {
            *q.entry(id).or_default() += n;
        }
        let mut requests = vec![];
        for (&id, &total) in &part {
            let c = &data.cats[&id];
            let left = total - loads[&id][first..last].iter().sum::<i32>();
            if left < 0 {
                warnings.push(format!(
                    "{} · {} acima da cota em blocos preservados.",
                    c.name,
                    hm(-left)
                ))
            }
            if left <= 0 {
                continue;
            }
            let min = ((c.min.unwrap_or(1) + g - 1) / g) as usize;
            let max = (c.max.unwrap_or(1440) / g) as usize;
            if c.archived || min > max {
                warnings.push(format!(
                    "{} · faltam {}. {}",
                    c.name,
                    hm(left),
                    if c.archived {
                        "Categoria arquivada."
                    } else {
                        "Limites incompatíveis com o intervalo."
                    }
                ));
                continue;
            }
            let count = taken[first * per..last * per]
                .iter()
                .enumerate()
                .filter(|(i, v)| **v == 0 && c.preferred((*i % per) as i32 * g))
                .count() as i64;
            requests.push((id, total, left, count, min, max))
        }
        requests.sort_by(|a, b| {
            (a.3 * b.2 as i64)
                .cmp(&(b.3 * a.2 as i64))
                .then(b.4.cmp(&a.4))
                .then(a.0.cmp(&b.0))
        });
        for (id, total, mut left, _, min, max) in requests {
            let c = &data.cats[&id];
            let mut order: Vec<_> = (first..last)
                .filter(|i| !options.off.contains(&(*i as i32)))
                .collect();
            let active = order.len();
            if active == 0 {
                continue;
            }
            order.sort_by_key(|i| loads[&id][*i]);
            let steps = (total / g) as usize;
            let mut goals = vec![0; days];
            for (i, d) in order.into_iter().enumerate() {
                goals[d] = ((steps / active + usize::from(i < steps % active)) as i32) * g
            }
            let mut pref = vec![0_usize; taken.len() + 1];
            for i in 0..taken.len() {
                pref[i + 1] = pref[i] + usize::from(c.preferred((i % per) as i32 * g))
            }
            let mut outside = 0;
            while (left / g) as usize >= min {
                let remaining = (left / g) as usize;
                let mut runs = 0;
                let mut room = 0;
                let mut count = 0;
                for &v in &taken[first * per..last * per] {
                    runs = if v == 0 { runs + 1 } else { 0 };
                    if runs == min {
                        room += min
                    } else if runs > min {
                        room += 1
                    }
                    if runs == min || runs == 2 * min {
                        count += 1
                    }
                }
                let split = remaining >= min * 2 && room >= remaining && count >= 2;
                let load = &loads[&id];
                let benefit = |d: usize, n: usize| {
                    let m = n as i32 * g;
                    m * (2 * (goals[d] - load[d]) - m)
                };
                let target = |d: usize| ((goals[d] - load[d] + g / 2) / g).max(0) as usize;
                let mut best: Option<(i32, usize, bool, bool, usize, usize)> = None;
                let mut gap = 0;
                let mut window = 0;
                for i in (first * per..last * per).rev() {
                    gap = if taken[i] == 0 { gap + 1 } else { 0 };
                    window = if pref[i + 1] > pref[i] { window + 1 } else { 0 };
                    let limit = gap.min(max).min(remaining);
                    if limit < min {
                        continue;
                    }
                    let d = i / per;
                    let night = per - i % per;
                    for n in [
                        limit,
                        min,
                        window,
                        remaining - min,
                        target(d).min(night),
                        night,
                        if limit > night {
                            night + target(d + 1)
                        } else {
                            0
                        },
                    ] {
                        if n < min || n > limit {
                            continue;
                        }
                        let ok = remaining == n || remaining - n >= min;
                        if split && !ok {
                            continue;
                        }
                        let gain = benefit(d, n.min(night))
                            + if n > night {
                                benefit(d + 1, n - night)
                            } else {
                                0
                            };
                        let good = pref[i + n] - pref[i];
                        let near = i > 0 && taken[i - 1] == id || taken.get(i + n) == Some(&id);
                        if best.is_none_or(|(x, y, v, w, m, j)| {
                            (gain, good * m, ok, near, n, Reverse(i))
                                > (x, y * n, v, w, m, Reverse(j))
                        }) {
                            best = Some((gain, good, ok, near, n, i))
                        }
                    }
                }
                let Some((_, good, _, _, n, i)) = best else {
                    break;
                };
                let mut b = Block::new(
                    id,
                    day(p.start, (i / per) as i32),
                    (i % per) as i32 * g,
                    n as i32 * g,
                );
                b.origin = "GERADO".into();
                b.id = -(blocks.len() as i64) - 1;
                mark(&b, p, g, &mut taken, &mut loads);
                blocks.push(b);
                left -= n as i32 * g;
                outside += (n - good) as i32 * g;
            }
            if left > 0 {
                warnings.push(format!(
                    "{} · faltam {}. {}",
                    c.name,
                    hm(left),
                    if left < g {
                        "Saldo inferior ao intervalo."
                    } else if left < min as i32 * g {
                        "Saldo inferior ao mínimo."
                    } else {
                        "Sem espaço compatível."
                    }
                ))
            }
            if outside > 0 {
                warnings.push(format!(
                    "{} · {} fora da janela preferida.",
                    c.name,
                    hm(outside)
                ))
            }
        }
    }
    if q.values().all(|n| *n == 0) {
        warnings.push("Só fixos e tarefas. As metas de referência não ocupam horários.".into());
    }
    blocks.sort_by_key(|b| (b.d, b.t));
    let save = blocks.iter().filter(|b| b.id <= 0).cloned().collect();
    Ok(Proposal {
        quota: q,
        blocks,
        warnings,
        free: taken.iter().filter(|v| **v == 0 || **v == -2).count() as i32 * g,
        action: Action::Blocks {
            delete,
            save,
            reserve: false,
            clear: reset.then_some(p),
        },
    })
}
