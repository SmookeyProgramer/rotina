use crate::model::*;
use anyhow::{bail, ensure, Context, Result};
use rusqlite::{backup::Backup, params, Connection as Db, OpenFlags};
use std::{
    fs,
    path::{Path, PathBuf},
};
const MIG: [&str; 7] = [
    include_str!("../resources/sql/V001.sql"),
    include_str!("../resources/sql/V002.sql"),
    include_str!("../resources/sql/V003.sql"),
    include_str!("../resources/sql/V004.sql"),
    include_str!("../resources/sql/V005.sql"),
    include_str!("../resources/sql/V006.sql"),
    include_str!("../resources/sql/V007.sql"),
];
fn version(db: &Db) -> Result<usize> {
    Ok(db.query_row("PRAGMA user_version", [], |r| r.get(0))?)
}
pub(crate) fn migrate(db: &mut Db, to: usize) -> Result<()> {
    let v = version(db)?;
    ensure!(v <= to, "Versão de banco mais recente que esta aplicação.");
    if v < to {
        let tx = db.transaction()?;
        for sql in &MIG[v..to] {
            tx.execute_batch(
                sql.split("-- INICIO DO CORPO")
                    .nth(1)
                    .unwrap()
                    .split("-- FIM DO CORPO")
                    .next()
                    .unwrap(),
            )?;
        }
        tx.pragma_update(None, "user_version", to)?;
        tx.commit()?;
    }
    Ok(())
}
pub fn open(path: &Path) -> Result<Db> {
    let mut db = Db::open(path)?;
    db.busy_timeout(std::time::Duration::from_secs(4))?;
    db.execute_batch("PRAGMA foreign_keys=ON;PRAGMA trusted_schema=OFF;")?;
    let v = version(&db)?;
    if v == 0 {
        ensure!(
            schema(&db)?.is_empty(),
            "Este banco não pertence ao Rotina."
        )
    }
    if v > 0 && v < MIG.len() {
        verify_schema(&db)?;
        let path = path.with_file_name(format!(
            "antes-do-Rust-v{}-{}.db",
            v,
            chrono::Local::now().format("%Y%m%d-%H%M%S%f")
        ));
        export(&db, &path)?;
    }
    db.execute_batch("PRAGMA journal_mode=WAL;")?;
    migrate(&mut db, MIG.len())?;
    Ok(db)
}
fn schema(db: &Db) -> Result<Vec<(String, String, String)>> {
    let mut q=db.prepare("SELECT type,name,coalesce(sql,'') FROM sqlite_master WHERE name NOT LIKE 'sqlite_%' AND NOT (name='android_metadata' AND type='table') ORDER BY type,name")?;
    let rows = q.query_map([], |r| {
        Ok((
            r.get(0)?,
            r.get(1)?,
            r.get::<_, String>(2)?.replace('\r', ""),
        ))
    })?;
    Ok(rows.collect::<rusqlite::Result<_>>()?)
}
fn verify_schema(db: &Db) -> Result<()> {
    let v = version(db)?;
    ensure!(
        (1..=MIG.len()).contains(&v),
        "Formato de backup incompatível."
    );
    let mut check = Db::open_in_memory()?;
    migrate(&mut check, v)?;
    ensure!(
        schema(db)? == schema(&check)?,
        "O esquema do arquivo diverge do Rotina."
    );
    ensure!(
        db.query_row("PRAGMA integrity_check(1)", [], |r| r.get::<_, String>(0))? == "ok"
            && !db.prepare("PRAGMA foreign_key_check")?.exists([])?,
        "Arquivo danificado ou com vínculos inválidos."
    );
    Ok(())
}
pub fn read_copy(path: &Path) -> Result<Db> {
    ensure!(
        fs::metadata(path)?.len() <= 64 * 1024 * 1024,
        "O limite é de 64 MiB."
    );
    let src = Db::open_with_flags(path, OpenFlags::SQLITE_OPEN_READ_ONLY)?;
    src.execute_batch("PRAGMA trusted_schema=OFF;")?;
    verify_schema(&src)?;
    let mut copy = Db::open_in_memory()?;
    copy_db(&src, &mut copy)?;
    migrate(&mut copy, MIG.len())?;
    load(&copy)?.validate_series()?;
    Ok(copy)
}
fn copy_db(src: &Db, dst: &mut Db) -> Result<()> {
    Backup::new(src, dst)?
        .step(-1)
        .and_then(|s| {
            if matches!(s, rusqlite::backup::StepResult::Done) {
                Ok(())
            } else {
                Err(rusqlite::Error::ExecuteReturnedResults)
            }
        })
        .context("Não foi possível concluir a cópia. Feche outras janelas do Rotina.")?;
    Ok(())
}
pub fn export(db: &Db, path: &Path) -> Result<()> {
    ensure!(!path.exists(), "Escolha um nome de arquivo novo.");
    let tmp = path.with_extension(format!(
        "tmp-{}-{}",
        std::process::id(),
        chrono::Local::now().timestamp_micros()
    ));
    let res = (|| -> Result<()> {
        let mut out = Db::open(&tmp)?;
        copy_db(db, &mut out)?;
        out.execute_batch("PRAGMA journal_mode=DELETE; VACUUM;")?;
        verify_schema(&out)?;
        drop(out);
        ensure!(
            fs::metadata(&tmp)?.len() <= 64 * 1024 * 1024,
            "Backup maior que 64 MiB."
        );
        ensure!(!path.exists(), "Escolha outro nome.");
        fs::rename(&tmp, path)?;
        Ok(())
    })();
    if res.is_err() {
        let _ = fs::remove_file(&tmp);
    }
    res
}
fn index(names: &[&str], v: String) -> Result<usize> {
    names
        .iter()
        .position(|x| x == &v)
        .context("Valor desconhecido na agenda.")
}
pub fn load(db: &Db) -> Result<Data> {
    let (step, week) = db.query_row(
        "SELECT granularidade_min,primeiro_dia_semana FROM configuracoes WHERE id=1",
        [],
        |r| Ok((r.get(0)?, r.get(1)?)),
    )?;
    let mut data = Data {
        step,
        week,
        cats: Map::new(),
        plans: Map::new(),
        references: Map::new(),
        days_off: Set::new(),
        series: vec![],
        blocks: vec![],
        tasks: vec![],
        notes: Map::new(),
        gaps: vec![],
    };
    macro_rules! rows{($sql:expr,$r:ident,$body:block)=>{{let mut stmt=db.prepare_cached($sql)?;let mut iter=stmt.query([])?;while let Some($r)=iter.next()? $body}}}
    rows!("SELECT id,nome,cor,arquivada,janela_inicio_min,janela_fim_min,bloco_minimo_min,bloco_maximo_min FROM categorias ORDER BY id",r,{
let c=Cat{id:r.get(0)?,name:r.get(1)?,color:r.get(2)?,archived:r.get(3)?,from:r.get(4)?,to:r.get(5)?,min:r.get(6)?,max:r.get(7)?};data.cats.insert(c.id,c);});
    rows!("SELECT dia FROM dias_sem_cotas", r, {
        data.days_off.insert(r.get(0)?);
    });
    rows!("SELECT tipo,inicio,categoria_id,cota_min,agendar FROM organogramas LEFT JOIN itens_organograma ON id=organograma_id",r,{
let p=Period{kind:index(&TYPES,r.get(0)?)?,start:r.get(1)?};
let entry=data.plans.entry(p).or_default();if let Some(cat)=r.get(2)?{
    entry.insert(cat,r.get(3)?);
    if !r.get::<_,bool>(4)?{data.references.entry(p).or_default().insert(cat);}
}
});
    let mut extras = Map::<Id, Vec<i32>>::new();
    rows!(
        "SELECT compromisso_id,inicio_min FROM horarios_fixos ORDER BY inicio_min",
        r,
        {
            extras.entry(r.get(0)?).or_default().push(r.get(1)?);
        }
    );
    let mut flexible = Map::<Id, DailyGoal>::new();
    rows!("SELECT compromisso_id,vezes FROM fixos_sem_horario", r, {
        flexible.insert(
            r.get(0)?,
            DailyGoal {
                goal: r.get(1)?,
                counts: Map::new(),
            },
        );
    });
    rows!(
        "SELECT compromisso_id,dia,feitas FROM progresso_fixos",
        r,
        {
            flexible
                .get_mut(&r.get::<_, Id>(0)?)
                .context("Compromisso sem meta.")?
                .counts
                .insert(r.get(1)?, r.get(2)?);
        }
    );
    let mut exceptions = Map::<Id, Exceptions>::new();
    rows!(
        "SELECT compromisso_id,data_ocorrencia,acao,inicio_min,duracao_min FROM excecoes_fixas",
        r,
        {
            exceptions.entry(r.get(0)?).or_default().insert(
                r.get(1)?,
                if r.get::<_, String>(2)? == "ALTERAR" {
                    Some((r.get(3)?, r.get(4)?))
                } else {
                    None
                },
            );
        }
    );
    rows!("SELECT id,categoria_id,titulo,dias_mascara,inicio_min,duracao_min,vigente_desde,vigente_ate,coalesce(unidade,'SEMANA'),coalesce(intervalo,1),coalesce(referencia,vigente_desde) FROM compromissos_fixos LEFT JOIN repeticoes_fixas ON id=compromisso_id ORDER BY vigente_desde,id",r,{
let id=r.get(0)?;let s=Series{id,flexible:flexible.remove(&id),extra:extras.remove(&id).unwrap_or_default(),cat:r.get(1)?,title:r.get(2)?,mask:r.get(3)?,t:r.get(4)?,n:r.get(5)?,start:r.get(6)?,end:r.get(7)?,unit:index(&UNITS,r.get(8)?)?,every:r.get(9)?,base:r.get(10)?,exceptions:exceptions.remove(&id).unwrap_or_default()};s.validate()?;data.series.push(s);});

    let mut real = Map::<Id, Vec<Part>>::new();
    rows!("SELECT bloco_id,dia,minutos,inicio_real,fim_real,fuso FROM realizado_diario ORDER BY bloco_id,dia",r,{
real.entry(r.get(0)?).or_default().push(Part{d:r.get(1)?,n:r.get(2)?,from:r.get(3)?,to:r.get(4)?,zone:r.get(5)?});});
    rows!("SELECT id,categoria_id,data_inicio,inicio_min,duracao_min,titulo,descricao,origem,compromisso_id,editado,travado FROM blocos ORDER BY data_inicio,inicio_min",r,{
let id=r.get(0)?;data.blocks.push(Block{id,cat:r.get(1)?,d:r.get(2)?,t:r.get(3)?,n:r.get(4)?,name:r.get(5)?,note:r.get(6)?,origin:r.get(7)?,fixed:r.get(8)?,edited:r.get(9)?,locked:r.get(10)?,actual:real.remove(&id).unwrap_or_default()});});
    let mut progress = Map::<Id, Map<Day, i32>>::new();
    rows!("SELECT tarefa_id,dia,feitas FROM progresso_tarefas", r, {
        progress
            .entry(r.get(0)?)
            .or_default()
            .insert(r.get(1)?, r.get(2)?);
    });
    let mut rules = Map::<Id, TaskRule>::new();
    rows!("SELECT tarefa_id,desde,ate,referencia,unidade,intervalo,dias,vezes FROM repeticoes_tarefas",r,{
        let id=r.get(0)?;
        let rule=TaskRule{calendar:Calendar{start:r.get(1)?,end:r.get(2)?,base:r.get(3)?,unit:index(&UNITS,r.get(4)?)?,every:r.get(5)?,mask:r.get(6)?},goal:r.get(7)?,counts:progress.remove(&id).unwrap_or_default()};
        rule.validate()?;
        rules.insert(id,rule);
    });
    rows!("SELECT id,tipo,inicio,categoria_id,dia,titulo,nota,icone,minutos,concluida FROM tarefas ORDER BY id",r,{
let key:String=r.get(7)?;let task=Task{rule:rules.remove(&r.get::<_,Id>(0)?),id:r.get(0)?,p:Period{kind:index(&TYPES,r.get(1)?)?,start:r.get(2)?},cat:r.get::<_,Option<Id>>(3)?.unwrap_or(0),day:r.get(4)?,title:r.get(5)?,note:r.get(6)?,icon:ICONS.iter().position(|(k,_)|*k==key).context("Ícone inválido.")?,minutes:r.get(8)?,done:r.get(9)?};data.tasks.push(task);});
    rows!("SELECT dia,texto FROM anotacoes", r, {
        data.notes.insert(r.get(0)?, r.get(1)?);
    });
    rows!("SELECT dia,inicio_min,fim_min FROM faixas_livres", r, {
        data.gaps.push((r.get(0)?, r.get(1)?, r.get(2)?));
    });
    Ok(data)
}
#[derive(Clone, Debug)]
pub enum Action {
    Release(Day, i32),
    Undo,
    Refresh,
    Note(Day, String),
    Settings(i32, i32),
    Category(Cat),
    RemoveCat(Id, Option<Id>),
    Plan(Period, Option<Quotas>),
    Schedule(Period, Quotas, PlanOptions),
    Task(Task),
    DeleteTask(Id),
    Progress(Id, Day, i32),
    FixedProgress(Id, Day, i32),
    Clear(Period),
    SaveSeries(Series),
    Stop(Series),
    Blocks {
        delete: Vec<Id>,
        save: Vec<Block>,
        reserve: bool,
        clear: Option<Period>,
    },
    Export(PathBuf),
    Preview(PathBuf),
    Restore,
}
impl Action {
    pub fn save(b: Block) -> Self {
        Self::Blocks {
            delete: vec![],
            save: vec![b],
            reserve: false,
            clear: None,
        }
    }
    pub fn text(&self) -> &str {
        match self {
            Self::Export(_) => "Backup salvo.",
            Self::Restore => "Agenda restaurada.",
            Self::Preview(_) | Self::Refresh => "",
            _ => "Alterações salvas.",
        }
    }
}
fn stop(db: &Db, id: Id, d: Day) -> Result<()> {
    ensure!(!db.prepare("SELECT 1 FROM progresso_fixos WHERE compromisso_id=? AND dia>=?")?.exists(params![id,d])?,
        "Há execuções registradas a partir de hoje. Desfaça essas marcações antes de alterar a série.");
    ensure!(!db.prepare("SELECT 1 FROM blocos JOIN realizado_diario ON id=bloco_id WHERE compromisso_id=? AND data_inicio>=?")?.exists(params![id,d])?,"Há ocorrências concluídas. Preserve o histórico.");
    db.execute(
        "DELETE FROM blocos WHERE compromisso_id=? AND data_inicio>=?",
        params![id, d],
    )?;
    db.execute(
        "DELETE FROM excecoes_fixas WHERE compromisso_id=? AND data_ocorrencia>=?",
        params![id, d],
    )?;
    db.execute(
        "DELETE FROM compromissos_fixos WHERE id=? AND vigente_desde>=?",
        params![id, d],
    )?;
    db.execute(
        "UPDATE compromissos_fixos SET vigente_ate=? WHERE id=?",
        params![day(d, -1), id],
    )?;
    Ok(())
}
fn series(db: &Db, s: &Series) -> Result<()> {
    s.validate()?;
    ensure!(
        s.next(s.start).is_some(),
        "Nenhuma ocorrência dentro da vigência."
    );
    let mut id = s.id;
    let mut progress = Vec::<(Day, i32)>::new();
    if id != 0 {
        let start: Day = db.query_row(
            "SELECT vigente_desde FROM compromissos_fixos WHERE id=?",
            [id],
            |r| r.get(0),
        )?;
        // Transferir somente as marcações compatíveis com a nova programação.
        // A transação restaura a série original em caso de conflito.
        if s.flexible.is_some() {
            let from = start.max(today());
            let mut query = db.prepare(
                "SELECT dia,feitas FROM progresso_fixos WHERE compromisso_id=? AND dia>=?",
            )?;
            let rows = query.query_map(params![id, from], |row| Ok((row.get(0)?, row.get(1)?)))?;
            for row in rows {
                let (d, n) = row?;
                ensure!(s.flexible_on(d).is_some_and(|e|e.goal>=n),
                    "A nova programação não comporta as execuções de {}. Preserve a data e a quantidade já concluída.",date(d));
                progress.push((d, n));
            }
            db.execute(
                "DELETE FROM progresso_fixos WHERE compromisso_id=? AND dia>=?",
                params![id, from],
            )?;
        }
        if start < today() {
            ensure!(
                s.start >= today(),
                "Não é possível sobrescrever o histórico."
            );
            stop(db, id, today())?;
            id = 0
        } else {
            stop(db, id, start)?
        }
    }
    db.execute(
        "INSERT INTO compromissos_fixos VALUES(?,?,?,?,?,?,?,?)",
        params![
            (id != 0).then_some(id),
            s.cat,
            s.title,
            s.mask,
            s.t,
            s.n,
            s.start,
            s.end
        ],
    )?;
    let id = db.last_insert_rowid();
    if let Some(f) = &s.flexible {
        db.execute(
            "INSERT INTO fixos_sem_horario VALUES(?,?)",
            params![id, f.goal],
        )?;
        for (d, n) in progress {
            db.execute(
                "INSERT INTO progresso_fixos VALUES(?,?,?)",
                params![id, d, n],
            )?;
        }
    }
    for &t in &s.extra {
        db.execute("INSERT INTO horarios_fixos VALUES(?,?)", params![id, t])?;
    }
    if s.unit != 1 || s.every != 1 {
        db.execute(
            "INSERT INTO repeticoes_fixas VALUES(?,?,?,?)",
            params![id, UNITS[s.unit], s.every, s.base],
        )?;
    }
    for (d, h) in &s.exceptions {
        db.execute(
            "INSERT INTO excecoes_fixas VALUES(?,?,?,?,?)",
            params![
                id,
                d,
                if h.is_some() { "ALTERAR" } else { "CANCELAR" },
                h.map(|v| v.0),
                h.map(|v| v.1)
            ],
        )?;
    }
    let data = load(db)?;
    data.validate_series()?;
    for b in data.blocks.iter().filter(|b| b.fixed.is_none()) {
        check_fixed(b, &[s.clone()])?;
    }
    Ok(())
}
fn check_fixed(b: &Block, series: &[Series]) -> Result<()> {
    for s in series {
        for offset in -1..=1 {
            let d = day(b.d, offset);
            for (t, n) in s.times(d) {
                ensure!(
                    b.t >= offset * 1440 + t + n || b.t + b.n <= offset * 1440 + t,
                    "Conflito com {} em {}.",
                    s.title,
                    date(d)
                );
            }
        }
    }
    Ok(())
}

fn write_block(db: &Db, b: &Block) -> Result<()> {
    let id = if b.id > 0 {
        db.execute("UPDATE blocos SET categoria_id=?,data_inicio=?,inicio_min=?,duracao_min=?,titulo=?,descricao=?,editado=?,travado=? WHERE id=?",params![b.cat,b.d,b.t,b.n,b.name,b.note,b.edited,b.locked,b.id])?;
        db.execute("DELETE FROM realizado_diario WHERE bloco_id=?", [b.id])?;
        b.id
    } else {
        db.execute("INSERT INTO blocos(categoria_id,data_inicio,inicio_min,duracao_min,titulo,descricao,origem,compromisso_id,editado,travado) VALUES(?,?,?,?,?,?,?,?,?,?)",params![b.cat,b.d,b.t,b.n,b.name,b.note,b.origin,b.fixed,b.edited,b.locked])?;
        db.last_insert_rowid()
    };
    for r in &b.actual {
        db.execute(
            "INSERT INTO realizado_diario VALUES(?,?,?,?,?,?)",
            params![id, r.d, r.n, r.from, r.to, r.zone],
        )?;
    }
    Ok(())
}
fn reserve(db: &Db, b: &Block, add: bool) -> Result<()> {
    for off in 0..=1 {
        let d = day(b.d, off);
        let a = (b.t - off * 1440).max(0);
        let z = (b.t + b.n - off * 1440).min(1440);
        if z <= a {
            continue;
        }
        let mut mask = [false; 1441];
        {
            let mut q = db.prepare("SELECT inicio_min,fim_min FROM faixas_livres WHERE dia=?")?;
            let mut rows = q.query([d])?;
            while let Some(r) = rows.next()? {
                mask[r.get::<_, usize>(0)?..r.get::<_, usize>(1)?].fill(true);
            }
        }
        mask[a as usize..z as usize].fill(add);
        db.execute("DELETE FROM faixas_livres WHERE dia=?", [d])?;
        let mut start = None;
        for (i, &v) in mask.iter().enumerate() {
            if v {
                start.get_or_insert(i);
            } else if let Some(t) = start.take() {
                db.execute("INSERT INTO faixas_livres VALUES(?,?,?)", params![d, t, i])?;
            }
        }
    }
    Ok(())
}
fn plan(db: &Db, p: Period, quota: Option<&Quotas>, schedule: Option<&Set<Id>>) -> Result<()> {
    db.execute(
        "DELETE FROM organogramas WHERE tipo=? AND inicio=?",
        params![TYPES[p.kind], p.start],
    )?;
    if let Some(q) = quota {
        ensure!(
            q.values().all(|n| (0..=p.cap()).contains(n))
                && q.iter()
                    .filter(|(id, _)| schedule.is_none_or(|set| set.contains(id)))
                    .map(|(_, n)| i64::from(*n))
                    .sum::<i64>()
                    <= i64::from(p.cap()),
            "Uma meta ou a soma das horas marcadas para agendar excede o período."
        );
        db.execute(
            "INSERT INTO organogramas(tipo,inicio) VALUES(?,?)",
            params![TYPES[p.kind], p.start],
        )?;
        let id = db.last_insert_rowid();
        for (cat, n) in q {
            db.execute(
                "INSERT INTO itens_organograma VALUES(?,?,?,?)",
                params![id, cat, n, schedule.is_none_or(|set| set.contains(cat))],
            )?;
        }
    }
    Ok(())
}
pub fn apply(db: &mut Db, action: &Action, external: i64) -> Result<Data> {
    let tx = db.transaction_with_behavior(rusqlite::TransactionBehavior::Immediate)?;
    ensure!(
        revision(&tx)? == external,
        "A agenda foi alterada em outra janela. Recarregue antes de salvar."
    );
    let db = &tx;
    match action {
        Action::Release(d, t) => {
            db.execute(
                "DELETE FROM faixas_livres WHERE dia=? AND inicio_min=?",
                params![d, t],
            )?;
        }
        Action::Note(d, text) => {
            db.execute("DELETE FROM anotacoes WHERE dia=?", [d])?;
            if !text.trim().is_empty() {
                db.execute("INSERT INTO anotacoes VALUES(?,?)", params![d, text])?;
            }
        }
        Action::Settings(g, w) => {
            db.execute(
                "UPDATE configuracoes SET granularidade_min=?,primeiro_dia_semana=? WHERE id=1",
                params![g, w],
            )?;
        }
        Action::Category(c) => {
            use unicode_normalization::UnicodeNormalization;
            let mut c = c.clone();
            c.name = c.name.nfc().collect();
            ensure!(!c.name.trim().is_empty(), "Dê um nome à categoria.");
            ensure!(
                !load(db)?
                    .cats
                    .values()
                    .any(|x| x.id != c.id && x.name.to_lowercase() == c.name.trim().to_lowercase()),
                "Já existe uma categoria com esse nome."
            );
            db.execute("INSERT INTO categorias VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET nome=excluded.nome,cor=excluded.cor,arquivada=excluded.arquivada,janela_inicio_min=excluded.janela_inicio_min,janela_fim_min=excluded.janela_fim_min,bloco_minimo_min=excluded.bloco_minimo_min,bloco_maximo_min=excluded.bloco_maximo_min",params![(c.id>0).then_some(c.id),c.name.trim(),c.color,c.archived,c.from,c.to,c.min,c.max])?;
        }
        Action::RemoveCat(id, new) => {
            if let Some(to) = new {
                let data = load(db)?;
                ensure!(
                    id != to && data.cats.get(to).is_some_and(|c| !c.archived),
                    "Escolha outra categoria ativa."
                );
                for (&p, original) in &data.plans {
                    if !original.contains_key(id) {
                        continue;
                    }
                    let mut q = original.clone();
                    if let Some(n) = q.remove(id) {
                        let mut scheduled = data.options(p).schedule;
                        // Uma transferência nunca transforma uma referência em horas obrigatórias.
                        if scheduled.contains(id) && (!q.contains_key(to) || scheduled.contains(to))
                        {
                            scheduled.insert(*to);
                        } else {
                            scheduled.remove(to);
                        }
                        *q.entry(*to).or_default() += n;
                        plan(db, p, Some(&q), Some(&scheduled))?;
                    }
                }
                for table in ["compromissos_fixos", "blocos", "tarefas"] {
                    db.execute(
                        &format!("UPDATE {table} SET categoria_id=? WHERE categoria_id=?"),
                        params![to, id],
                    )?;
                }
            }
            db.execute("DELETE FROM categorias WHERE id=?", [id])
                .context("Categoria em uso. Arquive ou transfira os vínculos.")?;
        }
        Action::Plan(p, q) => plan(db, *p, q.as_ref(), None)?,
        Action::Schedule(p, q, options) => {
            if p.kind < 2 {
                for i in 0..p.days() {
                    let d = day(p.start, i);
                    if options.off.contains(&i) {
                        db.execute("INSERT OR IGNORE INTO dias_sem_cotas VALUES(?)", [d])?;
                    } else {
                        db.execute("DELETE FROM dias_sem_cotas WHERE dia=?", [d])?;
                    }
                }
            }
            // Alterar só as folgas não deve ocultar um plano de outro período.
            if !q.is_empty()
                || db
                    .prepare("SELECT 1 FROM organogramas WHERE tipo=? AND inicio=?")?
                    .exists(params![TYPES[p.kind], p.start])?
            {
                plan(db, *p, Some(q), Some(&options.schedule))?;
            }
        }
        Action::Task(t) => {
            ensure!(
                t.day.is_none_or(|d| t.p.contains(d))
                    && t.minutes.is_none_or(|n| n > 0 && n <= t.p.cap())
                    && !t.title.trim().is_empty(),
                "Confira o título, a duração e a data da tarefa."
            );
            if let Some(rule) = &t.rule {
                rule.validate()?;
                ensure!(
                    t.minutes.is_none_or(|n| n * rule.goal <= 1440),
                    "A soma das durações desta tarefa ultrapassa 24 horas por dia."
                );
            }
            db.execute("INSERT INTO tarefas VALUES(?,?,?,?,?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET categoria_id=excluded.categoria_id,dia=excluded.dia,titulo=excluded.titulo,nota=excluded.nota,icone=excluded.icone,minutos=excluded.minutos,concluida=excluded.concluida",params![(t.id!=0).then_some(t.id),TYPES[t.p.kind],t.p.start,(t.cat!=0).then_some(t.cat),t.day,t.title.trim(),t.note,ICONS[t.icon].0,t.minutes,t.done])?;
            let id = if t.id == 0 {
                db.last_insert_rowid()
            } else {
                t.id
            };
            if let Some(r) = &t.rule {
                let c = &r.calendar;
                db.execute("INSERT INTO repeticoes_tarefas VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(tarefa_id) DO UPDATE SET desde=excluded.desde,ate=excluded.ate,referencia=excluded.referencia,unidade=excluded.unidade,intervalo=excluded.intervalo,dias=excluded.dias,vezes=excluded.vezes",params![id,c.start,c.end,c.base,UNITS[c.unit],c.every,c.mask,r.goal])?;
                if t.id != 0 {
                    for (&d, &n) in &r.counts {
                        db.execute(
                            "INSERT OR IGNORE INTO progresso_tarefas VALUES(?,?,?)",
                            params![id, d, n],
                        )?;
                    }
                }
            } else if t.id != 0 {
                ensure!(
                    !db.prepare("SELECT 1 FROM progresso_tarefas WHERE tarefa_id=? AND feitas>0")?
                        .exists([id])?,
                    "Há realizações salvas. Encerre a repetição definindo a data final."
                );
                db.execute("DELETE FROM repeticoes_tarefas WHERE tarefa_id=?", [id])?;
            }
        }
        Action::FixedProgress(id, d, delta) => {
            let data = load(db)?;
            let e = data
                .series
                .iter()
                .find(|s| s.id == *id)
                .and_then(|s| s.flexible_on(*d))
                .context("Não há compromisso sem horário nessa data.")?;
            ensure!(matches!(delta, -1 | 1), "Registro inválido.");
            let n = e.done + delta;
            ensure!((0..=e.goal).contains(&n), "Quantidade fora da meta diária.");
            if n == 0 {
                db.execute(
                    "DELETE FROM progresso_fixos WHERE compromisso_id=? AND dia=?",
                    params![id, d],
                )?;
            } else {
                db.execute("INSERT INTO progresso_fixos VALUES(?,?,?) ON CONFLICT(compromisso_id,dia) DO UPDATE SET feitas=excluded.feitas",params![id,d,n])?;
            }
        }
        Action::Progress(id, d, delta) => {
            let data = load(db)?;
            let task = data
                .tasks
                .iter()
                .find(|t| t.id == *id)
                .context("Tarefa ausente.")?;
            let rule = task.rule.as_ref().context("Tarefa sem repetição.")?;
            ensure!(
                rule.calendar.next(*d) == Some(*d),
                "Este dia não pertence à repetição."
            );
            let before = *rule.counts.get(d).unwrap_or(&0);
            ensure!(
                before >= 0 && matches!(delta, -1 | 1),
                "Registro de tarefa inválido."
            );
            let value = before + delta;
            ensure!(
                (0..=rule.goal).contains(&value),
                "Quantidade fora da meta diária."
            );
            if value == 0 {
                db.execute(
                    "DELETE FROM progresso_tarefas WHERE tarefa_id=? AND dia=?",
                    params![id, d],
                )?;
            } else {
                db.execute("INSERT INTO progresso_tarefas VALUES(?,?,?) ON CONFLICT(tarefa_id,dia) DO UPDATE SET feitas=excluded.feitas",params![id,d,value])?;
            }
        }
        Action::DeleteTask(id) => {
            db.execute("DELETE FROM tarefas WHERE id=?", [id])?;
        }
        Action::Clear(p) => {
            ensure!(p.kind == 0, "Escolha um dia.");
            for task in load(db)?
                .tasks
                .iter()
                .filter(|t| t.rule.is_some() && !t.entries(*p).is_empty())
            {
                db.execute(
                    "INSERT OR REPLACE INTO progresso_tarefas VALUES(?,?,-1)",
                    params![task.id, p.start],
                )?;
            }
            db.execute(
                "DELETE FROM tarefas WHERE tipo='DIA' AND inicio=? AND id NOT IN (SELECT tarefa_id FROM repeticoes_tarefas)",
                [p.start],
            )?;
        }
        Action::SaveSeries(s) => series(db, s)?,
        Action::Stop(s) => stop(db, s.id, today())?,
        Action::Blocks {
            delete,
            save,
            reserve: keep,
            clear,
        } => {
            let before = load(db)?;
            for id in delete {
                let b = before
                    .blocks
                    .iter()
                    .find(|b| b.id == *id)
                    .context("Bloco ausente.")?;
                ensure!(
                    !b.protected(),
                    "Blocos fixos e concluídos estão protegidos."
                );
                if *keep {
                    reserve(db, b, true)?;
                }
                db.execute("DELETE FROM blocos WHERE id=?", [id])?;
            }
            if let Some(p) = clear {
                db.execute(
                    "DELETE FROM faixas_livres WHERE dia>=? AND dia<?",
                    params![p.start, p.end()],
                )?;
            }
            for b in save {
                if let Some(id) = b.fixed {
                    ensure!(
                        before.series.iter().any(|s| s.id == id
                            && s.cat == b.cat
                            && s.times(b.d).any(|h| h == (b.t, b.n))),
                        "Ajuste o horário na série fixa."
                    );
                } else {
                    check_fixed(b, &before.series)?;
                    if b.origin != "GERADO" || b.edited {
                        reserve(db, b, false)?;
                    }
                }
                write_block(db, b).context("Confira se o horário está disponível.")?;
            }
        }
        _ => bail!("Operação inválida."),
    }
    let data = load(db)?;
    tx.commit()?;
    Ok(data)
}
pub fn revision(db: &Db) -> Result<i64> {
    Ok(db.query_row("PRAGMA data_version", [], |r| r.get(0))?)
}

pub struct Store {
    db: Db,
    rev: i64,
    undo: Option<Db>,
    import: Option<(Db, PathBuf, Vec<u8>)>,
    path: PathBuf,
}
impl Store {
    pub fn new(path: &Path) -> Result<Self> {
        let db = open(path)?;
        Ok(Self {
            rev: revision(&db)?,
            db,
            undo: None,
            import: None,
            path: path.into(),
        })
    }
    pub fn run(&mut self, action: &Action) -> Result<(Data, Option<String>)> {
        let mut msg = None;
        let data = match action {
            Action::Undo => {
                let snapshot = self.undo.take().context("Nada para desfazer.")?;
                ensure!(
                    revision(&self.db)? == self.rev,
                    "A agenda mudou. Recarregue os dados."
                );
                copy_db(&snapshot, &mut self.db)?;
                self.rev = revision(&self.db)?;
                load(&self.db)?
            }
            Action::Refresh => {
                self.undo = None;
                self.rev = revision(&self.db)?;
                load(&self.db)?
            }
            Action::Export(path) => {
                export(&self.db, path)?;
                load(&self.db)?
            }
            Action::Preview(path) => {
                ensure!(
                    fs::canonicalize(path)? != fs::canonicalize(&self.path)?,
                    "Escolha um arquivo de backup."
                );
                let snapshot = read_copy(path)?;
                let bytes = fs::read(path)?;
                let d = load(&snapshot)?;
                msg=Some(format!("Substituir toda a agenda por esta cópia? Ela contém {} categorias, {} organogramas, {} compromissos, {} blocos, {} parcelas realizadas, {} tarefas e {} anotações. Antes da troca será salva uma cópia da agenda atual.",d.cats.len(),d.plans.len(),d.series.len(),d.blocks.len(),d.blocks.iter().map(|b|b.actual.len()).sum::<usize>(),d.tasks.len(),d.notes.len()));
                self.import = Some((snapshot, path.clone(), bytes));
                load(&self.db)?
            }
            Action::Restore => {
                self.undo = None;
                let (snapshot, path, bytes) =
                    self.import.take().context("Escolha o arquivo novamente.")?;
                ensure!(
                    fs::metadata(&path)?.len() == bytes.len() as u64 && fs::read(&path)? == bytes,
                    "O arquivo mudou. Escolha novamente a cópia."
                );
                ensure!(
                    revision(&self.db)? == self.rev,
                    "A agenda mudou. Selecione novamente a cópia."
                );
                export(
                    &self.db,
                    &self.path.with_file_name(format!(
                        "antes-de-restaurar-{}.db",
                        chrono::Local::now().format("%Y%m%d-%H%M%S%f")
                    )),
                )?;
                copy_db(&snapshot, &mut self.db)?;
                self.rev = revision(&self.db)?;
                load(&self.db)?
            }
            _ => {
                let mut snapshot = Db::open_in_memory()?;
                copy_db(&self.db, &mut snapshot)?;
                let data = apply(&mut self.db, action, self.rev)?;
                self.undo = Some(snapshot);
                data
            }
        };
        Ok((data, msg))
    }
}
