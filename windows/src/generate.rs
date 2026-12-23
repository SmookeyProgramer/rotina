use crate::{db::Action, model::*};
use anyhow::{ensure, Context, Result};
use std::cmp::Reverse;
#[derive(Clone)]
pub struct Proposal {
    pub blocks: Vec<Block>,
    pub warnings: Vec<String>,
    pub quota: Quotas,
    pub free: i32,
    pub action: Action,
}
pub fn quotas(data: &Data, p: Period, warnings: &mut Vec<String>) -> Result<Quotas> {
    const DEN: i64 = 377580;
    let mut sources = vec![];
    for k in std::iter::once(p.kind).chain((0..3).filter(|i| *i != p.kind)) {
        let mut parts = Map::<Id, i64>::new();
        let mut available = true;
        for n in 0..p.days() {
            let source = Period::new(
                k,
                if k == 2 && p.kind == 1 {
                    day(p.start, n)
                } else {
                    p.start
                },
                data.week,
            );
            if let Some(q) = data.plans.get(&source) {
                for (&id, &v) in q {
                    *parts.entry(id).or_default() +=
                        i64::from(v) * (DEN / i64::from(source.days()));
                }
            } else {
                available = false;
                break;
            }
        }
        if available {
            sources.push((k, parts))
        }
    }
    let (k, base) = sources
        .first()
        .context("Salve um organograma para este período ou um período de origem.")?;
    for (&id, c) in &data.cats {
        if sources
            .iter()
            .any(|(_, s)| s.get(&id).unwrap_or(&0) != base.get(&id).unwrap_or(&0))
        {
            warnings.push(format!("Cotas diferentes entre períodos para {}.", c.name))
        }
    }
    if *k == p.kind {
        return Ok(data.plans[&p].clone());
    }
    warnings.push(format!(
        "Cotas convertidas do organograma {} pelo número real de dias.",
        ["diário", "semanal", "mensal"][*k]
    ));
    let unit = DEN * i64::from(data.step);
    let mut v: Quotas = base
        .iter()
        .map(|(&id, &t)| (id, (t / unit) as i32 * data.step))
        .collect();
    let mut rest: Vec<_> = base
        .iter()
        .map(|(&id, &t)| (Reverse(t % unit), id))
        .collect();
    rest.sort();
    for (_, id) in rest
        .into_iter()
        .take((base.values().map(|n| n % unit).sum::<i64>() / unit) as usize)
    {
        *v.get_mut(&id).unwrap() += data.step
    }
    Ok(v)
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
    let mut warnings = vec![];
    let q = quotas(data, p, &mut warnings)?;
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
    let mut requests = vec![];
    for (&id, c) in &data.cats {
        let total = q.get(&id).copied().unwrap_or(0);
        let left = total - loads[&id].iter().sum::<i32>();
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
        let count = taken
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
        let mut order: Vec<_> = (0..days).collect();
        order.sort_by_key(|i| loads[&id][*i]);
        let steps = (total / g) as usize;
        let mut goals = vec![0; days];
        for (i, d) in order.into_iter().enumerate() {
            goals[d] = ((steps / days + usize::from(i < steps % days)) as i32) * g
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
            for &v in &taken {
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
            for i in (0..taken.len()).rev() {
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
                        (gain, good * m, ok, near, n, Reverse(i)) > (x, y * n, v, w, m, Reverse(j))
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
    blocks.sort_by_key(|b| (b.d, b.t));
    let save = blocks.iter().filter(|b| b.id <= 0).cloned().collect();
    Ok(Proposal {
        quota: q,
        blocks,
        warnings,
        free: taken.iter().filter(|v| **v == 0).count() as i32 * g,
        action: Action::Blocks {
            delete,
            save,
            reserve: false,
            clear: reset.then_some(p),
        },
    })
}
