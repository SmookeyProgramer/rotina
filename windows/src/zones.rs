use crate::model::{day, Day, Part};
use anyhow::{bail, ensure, Context, Result};
use chrono::{DateTime, FixedOffset, LocalResult, TimeZone};
use chrono_tz::Tz;
pub fn local_name() -> String {
    iana_time_zone::get_timezone().unwrap_or_else(|_| chrono::Local::now().offset().to_string())
}
pub fn resolve(d: Day, m: i32, zone: &str, choice: usize) -> Result<DateTime<FixedOffset>> {
    let ts = d
        .and_hms_opt((m / 60) as u32, (m % 60) as u32, 0)
        .context("Horário inválido.")?;
    let z = zone.trim();
    if let Ok(offset) = z.parse::<FixedOffset>() {
        return offset
            .from_local_datetime(&ts)
            .single()
            .context("Deslocamento inválido.");
    }
    let tz = z
        .parse::<Tz>()
        .map_err(|_| anyhow::anyhow!("Fuso inválido. Use um nome como America/Sao_Paulo."))?;
    Ok(match tz.from_local_datetime(&ts) {
        LocalResult::None => bail!("Esse horário não existe no fuso escolhido."),
        LocalResult::Single(t) => t,
        LocalResult::Ambiguous(a, b) => match choice {
            1 => a,
            2 => b,
            _ => bail!("Horário ambíguo. Selecione a primeira ou a segunda ocorrência."),
        },
    }
    .fixed_offset())
}
pub fn parts(
    start: DateTime<FixedOffset>,
    end: DateTime<FixedOffset>,
    zone: &str,
) -> Result<Vec<Part>> {
    ensure!(end >= start, "O fim real é anterior ao início.");
    let tz = zone.trim().parse::<Tz>().ok();
    let end = if let Some(z) = tz {
        end.with_timezone(&z).fixed_offset()
    } else {
        end.with_timezone(start.offset())
    };
    let mut a = start;
    let mut v = vec![];
    loop {
        let d = a.date_naive();
        let stop = if d == end.date_naive() {
            end
        } else {
            let next = day(d, 1);
            let t = (0..1440)
                .find_map(|m| resolve(next, m, zone, 1).ok())
                .context("Não foi possível determinar o início do dia.")?;
            t.min(end)
        };
        ensure!(stop >= a && (stop > a || stop == end), "Duração inválida.");
        v.push(Part {
            d,
            n: (stop - a).num_minutes() as i32,
            from: Some(a.to_rfc3339()),
            to: Some(stop.to_rfc3339()),
            zone: Some(zone.trim().into()),
        });
        if stop == end {
            break;
        }
        a = stop;
    }
    Ok(v)
}
