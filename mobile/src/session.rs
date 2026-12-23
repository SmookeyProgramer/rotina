use crate::{
    db::{Action, Store},
    form::{ok_step, Form, What},
    generate::{generate, generate_mode, Proposal},
    model::*,
    paper::{self, Line},
    ui::categories,
};
use anyhow::{bail, ensure, Context, Result};
use serde_json::{json, Value};
use std::{
    fs,
    path::{Path, PathBuf},
};

pub struct Session {
    store: Store,
    pub data: Data,
    pub date: Day,
    pub kind: usize,
    pub tab: usize,
    pub form: Option<Form>,
    pub proposal: Option<Proposal>,
    pub draft: Option<Vec<Line>>,
    pub undo: bool,
    pub page: usize,
    pub show_archived: bool,
    pub copied: Option<(Quotas, PlanOptions)>,
    pending: Option<Action>,
    cache: PathBuf,
}
fn text<'a>(v: &'a Value, k: &str) -> &'a str {
    v[k].as_str().unwrap_or_default()
}
fn checked(v: &Value, k: &str) -> bool {
    v[k].as_bool().unwrap_or(false)
}
fn index(v: &Value, k: &str, max: usize) -> Result<usize> {
    let n = v[k].as_u64().unwrap_or(0) as usize;
    ensure!(n < max, "Confira a seleção.");
    Ok(n)
}
fn bind(f: &mut Form, v: &Value, data: &Data) -> Result<()> {
    if v.get("cat").is_some() {
        let list = categories(f, data);
        f.cat = list[index(v, "cat", list.len())?]
    }
    macro_rules! field { ($($k:ident),+) => { $(if let Some(s)=v[stringify!($k)].as_str(){f.$k=s.trim().into();})+ } }
    field!(
        name, start, end, date, until, note, max, duration, exdate, exfrom, exto, since, interval,
        times, extra
    );
    f.frequency = index(v, "frequency", crate::form::FREQUENCIES.len())?;
    f.locked = checked(v, "locked");
    f.flag = checked(v, "flag");
    f.full = checked(v, "full");
    f.flexible = checked(v, "flexible");
    f.cancel = checked(v, "cancel");
    f.icon = index(v, "icon", ICONS.len())?;
    f.unit = index(v, "unit", 4)?;
    for i in 0..7 {
        f.days[i] = checked(v, &format!("w{i}"))
    }
    for i in 0..2 {
        f.zone[i] = text(v, &format!("zone{i}")).into();
        f.offset[i] = index(v, &format!("off{i}"), 3)?;
    }
    if let What::Cat(c) = &mut f.what {
        let color = text(v, "color").trim();
        ensure!(
            color.len() == 7
                && color.starts_with('#')
                && color[1..].bytes().all(|b| b.is_ascii_hexdigit()),
            "Use uma cor como #167867."
        );
        c.color = color.to_owned();
    }
    Ok(())
}

impl Session {
    pub fn open(path: &Path, cache: &Path) -> Result<Self> {
        fs::create_dir_all(path.parent().context("Caminho inválido.")?)?;
        fs::create_dir_all(cache)?;
        let mut store = Store::new(path)?;
        let data = store.run(&Action::Refresh)?.0;
        Ok(Self {
            store,
            data,
            date: today(),
            kind: 0,
            tab: 0,
            form: None,
            proposal: None,
            draft: None,
            undo: false,
            page: 0,
            show_archived: false,
            copied: None,
            pending: None,
            cache: cache.into(),
        })
    }
    pub fn period(&self) -> Period {
        Period::new(self.kind, self.date, self.data.week)
    }
    fn plan_options(&self, v: &Value) -> PlanOptions {
        let p = self.period();
        let mut options = self
            .copied
            .as_ref()
            .map(|(_, opts)| opts.clone())
            .unwrap_or_else(|| self.data.options(p));
        for &id in self.data.cats.keys() {
            let key = format!("use{id}");
            if let Some(active) = v[&key].as_bool() {
                if active {
                    options.schedule.insert(id);
                } else {
                    options.schedule.remove(&id);
                }
            }
        }
        if p.kind < 2 {
            for i in 0..p.days() {
                if let Some(active) = v[format!("day{i}")].as_bool() {
                    if active {
                        options.off.remove(&i);
                    } else {
                        options.off.insert(i);
                    }
                }
            }
        }
        options
    }
    fn reset(&mut self) {
        self.page = 0;
        self.show_archived = false;
        self.form = None;
        self.proposal = None;
        self.draft = None;
        self.copied = None;
        self.pending = None;
    }
    fn ask(&mut self, a: Action, message: &str) -> Result<Value> {
        self.pending = Some(a);
        Ok(json!({"confirm":message}))
    }
    fn commit(&mut self, a: Action) -> Result<Value> {
        let (data, summary) = self.store.run(&a)?;
        if let Some(s) = summary {
            return self.ask(Action::Restore, &s);
        }
        self.undo = !matches!(a, Action::Refresh | Action::Restore | Action::Undo);
        self.data = data;
        self.reset();
        self.view(a.text())
    }
    fn doc(&mut self, cmd: &str) -> Result<Value> {
        let p = self.period();
        let (file, kind) = if cmd == "backup" {
            (format!("Rotina-{}.db", today()), "export")
        } else {
            (format!("Rotina-{}-{}.pdf", TYPES[p.kind], p.start), cmd)
        };
        let path = self.cache.join(&file);
        if path.exists() {
            fs::remove_file(&path)?
        }
        if cmd == "backup" {
            self.store.run(&Action::Export(path))?;
        } else {
            let blocks = self.data.projected(p);
            let lines = self
                .draft
                .clone()
                .unwrap_or_else(|| paper::draft(&self.data, p, &blocks));
            let pages = paper::layout(&self.data, p, &blocks, &lines)?;
            // O PDF portátil usa WinAnsi. Preservar a diagramação e deixar o Android
            // desenhar com as fontes do aparelho quando o texto exige outros glifos.
            if paper::pdf(&pages).is_err() {
                let draw: Vec<_> = pages
                    .iter()
                    .map(|page| {
                        paper::primitives(page)
                            .into_iter()
                            .filter_map(|item| match item {
                                paper::Item::Text(x, y, pt, s) => {
                                    Some(json!(["text", x, y, pt, s]))
                                }
                                paper::Item::Rule(x, y, a, b) => Some(json!(["line", x, y, a, b])),
                                paper::Item::Box(..) => None,
                            })
                            .collect::<Vec<_>>()
                    })
                    .collect();
                return Ok(json!({"document":kind,"name":file,"draw":draw}));
            }
            paper::save(&path, &pages)?;
        }
        Ok(json!({"document":kind,"name":file}))
    }
    fn review(&mut self, v: &Value) -> Result<Vec<Line>> {
        let p = self.period();
        ensure!(p.kind == 0, "Escolha o dia para editar.");
        let blocks = self.data.projected(p);
        let mut lines = self
            .draft
            .clone()
            .unwrap_or_else(|| paper::draft(&self.data, p, &blocks));
        for (i, l) in lines.iter_mut().enumerate() {
            for (k, f) in [
                ("name", &mut l.title),
                ("cat", &mut l.cat),
                ("start", &mut l.from),
                ("end", &mut l.to),
            ] {
                if let Some(s) = v[format!("{k}{i}")].as_str() {
                    *f = s.trim().to_owned()
                }
            }
        }
        Ok(lines)
    }
    pub fn event(&mut self, key: &str, v: &Value) -> Result<Value> {
        let (cmd, arg) = key.split_once(':').unwrap_or((key, ""));
        let p = self.period();
        let id = || arg.parse::<Id>().context("Item inválido.");
        let pos = || arg.parse::<usize>().context("Posição inválida.");
        let cat = || {
            self.data
                .cats
                .get(&id()?)
                .cloned()
                .context("Categoria ausente.")
        };
        let task = || {
            self.data
                .tasks
                .iter()
                .find(|t| t.id.to_string() == arg && !t.entries(p).is_empty())
                .cloned()
                .context("Tarefa ausente.")
        };
        let series = || {
            self.data
                .series
                .iter()
                .find(|s| s.id.to_string() == arg)
                .cloned()
                .context("Compromisso ausente.")
        };
        match cmd {
            "measure" => {
                let mut total = 0i64;
                let mut reference=0i64;
                let opts=self.plan_options(v);
                let mut valid = true;
                let mut details = json!({});
                let real = self.data.totals(p,&self.data.projected(p));
                for &id in self.data.cats.keys() {
                    let k = format!("q{id}");
                    let input=text(v,&k).trim();
                    let actual = real.get(&id).map_or(0,|n|n.1);
                    if let Ok(n)=if input.is_empty(){Ok(0)}else{number(input)}{
                        if n>p.cap(){valid=false;details[k]=json!([0,"A meta excede este período."]);continue;}
                        if opts.schedule.contains(&id){total+=i64::from(n);}else{reference+=i64::from(n);}
                        let avg=if p.kind>0 && opts.active(p)>0{format!(" · Média de {} por dia",opts.daily_hint(p,n))}else{String::new()};
                        details[k]=json!([n,format!("{}{} · Feito {} · Saldo {}",hm(n),avg,hm(actual),hm(n-actual))]);
                    }else{
                        valid=false;
                        details[k]=json!([0,"Use minutos ou h:mm"]);
                    }
                }
                let left=(i64::from(p.cap())-total).clamp(-2_000_000_000,2_000_000_000) as i32;
                let info=if !valid{"Confira os valores".into()}else if left<0{format!("Excesso de {}",hm(-left))}
                    else if opts.active(p)==0{"Sem cotas nos dias selecionados".into()}
                    else if total>i64::from(opts.active(p)*1440){"As horas marcadas não cabem nos dias selecionados.".into()}
                    else{format!("{} para agendar · {} de referência",hm(total as i32),hm(reference.min(i64::from(i32::MAX)) as i32))};
                return Ok(json!({"measure":details,"info":info,"valid":valid && left>=0,"sum":if opts.active(p)>0{total.min(i64::from(p.cap()))}else{0}}))
            }
            "view"=>{},
            "confirm"=>{let a=self.pending.take().context("Confirmação expirada.")?;return self.commit(a)}
            "reload"=>return self.commit(Action::Refresh),
            "undo"=>return self.ask(Action::Undo,"Desfazer a última alteração salva?"),
            "back"=>{
                if self.form.take().is_none() && self.proposal.take().is_none() && self.draft.take().is_none(){
                    if self.tab==0{return Ok(json!({"exit":true}))}
                    self.tab=if self.tab>4{4}else{0};
                }
                self.reset()
            }
            "tab"=>{let n=pos()?;ensure!(n<=8,"Tela inválida.");self.reset();self.tab=n;if n==7 && self.kind==2{self.kind=0}}
            "period"=>{let n=pos()?;ensure!(n<=2 && (self.tab!=7 || n<2),"Período inválido."); self.kind=n;self.reset()}
            "today"=>{self.reset();self.date=today();self.kind=0;}
            "date"=>{self.date=parse_day(arg)?;self.reset()}
            "prev"|"next"=>{
                let inc=if cmd=="next"{1}else{-1};
                let d=match self.kind{0=>day(self.date,inc),1=>day(self.date,7*inc),_=>month(self.date,inc)};
                self.date=parse_day(&date(d))?;self.reset();
            }
            "page"=>self.page=pos()?,
            "notes"=>return self.commit(Action::Note(self.date,text(v,"notes").to_owned())),
            "settings"=>return self.ask(Action::Settings([5,10,15,30][index(v,"step",4)?],index(v,"week",7)? as i32+1),"Salvar ajustes? As datas antigas continuarão no histórico."),
            "new"|"newseries" if !self.data.has_categories()=>self.form=Some(Form::new_category()),
            "new"=>self.form=Some(Form::block(&self.data,self.date)),
            "newtask"=>self.form=Some(Form::task(p,id()?)),
            "newcat"=>self.form=Some(Form::new_category()),
            "archived"=>self.show_archived=!self.show_archived,
            "newseries"=>self.form=Some(Form::fixed(&self.data,self.date)),
            "task"=>self.form=Some(Form::new(What::Task(task()?))),
            "tick"=>{let mut t=task()?;ensure!(t.rule.is_none(),"Escolha uma data.");t.done=!t.done;return self.commit(Action::Task(t))}
            "plus"|"minus"|"fixed_plus"|"fixed_minus"=>{
                let (key,day)=arg.split_once(':').context("Data ausente.")?;
                let date=parse_day(day)?;
                ensure!(p.contains(date),"Escolha um dia deste período.");
                let delta=if cmd.ends_with("plus"){1}else{-1};
                return self.commit(if cmd.starts_with("fixed_"){Action::FixedProgress(key.parse()?,date,delta)}
                    else{Action::Progress(key.parse()?,date,delta)})
            }
            "del_task"=>{
                let t=task()?;
                return self.ask(Action::DeleteTask(t.id),if t.rule.is_some(){"Excluir a série inteira e seu progresso em todas as datas?"}else{"Excluir esta tarefa?"})
            }
            "clear"=>return self.ask(Action::Clear(p),"Excluir tarefas deste dia e omitir as repetições nesta data? As demais datas e listas serão mantidas."),
            "cat"=>self.form=Some(Form::new(What::Cat(cat()?))),
            "transfer"=>self.form=Some(Form::new(What::Transfer(cat()?.id))),
            "del_cat"=>return self.ask(Action::RemoveCat(cat()?.id,None),"Excluir a categoria sem vínculos?"),
            "series"=>self.form=Some(Form::new(What::Series(series()?))),
            "stop"=>return self.ask(Action::Stop(series()?),"Encerrar a série a partir de hoje e preservar o histórico?"),
            "release"=>return self.ask(Action::Release(self.date,arg.parse()?),"Liberar este horário para o gerador?"),
            "edit"|"split"|"clone"|"lock"|"done"|"record"|"remove"|"reserve"=>{
                let mut b=self.data.projected(p).get(pos()?).cloned().context("Bloco ausente.")?;
                if b.fixed.is_some(){ensure!(matches!(cmd,"clone"|"record"|"done"),"Edite o compromisso fixo na série.")}
                match cmd{
                    "edit"=>self.form=Some(Form::new(What::Block(b))),
                    "split"=>self.form=Some(Form::new(What::Split(b))),
                    "record"=>self.form=Some(Form::new(What::Done(b))),
                    "clone"=>{
                        let mut x=Block::new(b.cat,day(b.d,(b.t+b.n)/1440),(b.t+b.n)%1440,b.n);
                        x.name=b.name;x.note=b.note;self.form=Some(Form::new(What::Block(x)))
                    }
                    "lock"=>{b.locked=!b.locked;return self.commit(Action::save(b))}
                    "done"=>{
                        if b.done(){b.actual.clear();return self.ask(Action::save(b),"Remover o tempo realizado deste bloco?")}
                        b.inform(b.n);return self.commit(Action::save(b))
                    }
                    _=>{
                        ensure!(!b.protected(),"Bloco protegido.");
                        return self.ask(Action::Blocks{delete:vec![b.id],save:vec![],clear:None,reserve:cmd=="reserve"},
                        if cmd=="reserve"{"Remover o bloco e reservar a faixa livre?"}else{"Remover este bloco?"})
                    }
                }
            }
            "save"|"except"|"unexcept"=>{
                let f=self.form.as_mut().context("Abra novamente a edição.")?;
                bind(f,v,&self.data)?;
                if cmd=="save"{
                    let (action,message)=f.make(&self.data)?;
                    if let Some(m)=message{return self.ask(action,&m)}
                    return self.commit(action)
                }
                let What::Series(s)=&mut f.what else{bail!("Escolha uma série.")};
                let d=parse_day(if cmd=="except"{&f.exdate}else{arg})?;
                ensure!(s.start>=today() || d>=today(),"Escolha uma data a partir de hoje.");
                if cmd=="unexcept"{s.exceptions.remove(&d);}
                else{
                    let ex=if f.cancel{None}else{let (t,n)=hours(&f.exfrom,&f.exto,false)?;ok_step(&self.data,t,n)?;Some((t,n))};
                    s.exceptions.insert(d,ex);
                }
                return self.view("Exceções ajustadas. Salve o compromisso para confirmar.")
            }
            "plan"=>{
                let mut q=Quotas::new();
                for (&id,c) in &self.data.cats{
                    let s=text(v,&format!("q{id}")).trim();
                    let n=if s.is_empty(){0}else{number(s).with_context(||format!("Confira {}.",c.name))?};
                    if n>0{q.insert(id,n);}
                }
                let opts=self.plan_options(v);
                ensure!(q.values().all(|n|*n<=p.cap()) && opts.scheduled(&q)<=i64::from(p.cap()),"Uma meta ou a soma das horas a agendar excede o período.");
                let action=Action::Schedule(p,q,opts);
                if self.data.plans.contains_key(&p){return self.ask(action,"Substituir as cotas salvas neste período?")}
                return self.commit(action)
            }
            "del_plan"=>return self.ask(Action::Plan(p,None),"Excluir só as cotas deste período?"),
            "copy"=>{
                let src=Period::new(p.kind,parse_day(text(v,"source"))?,self.data.week);
                let mut opts=self.data.options(src);
                if p.kind==2 {opts.off=self.data.options(p).off;}
                self.copied=Some((self.data.plans.get(&src).context("Não há cotas salvas na data de origem.")?.clone(),opts));
                return self.view("Cópia pronta para editar. Salve para confirmar.")
            }
            "simulate"=>self.proposal=Some(generate(&self.data,p,checked(v,"zero"))?),
            "simple"=>self.proposal=Some(generate_mode(&self.data,p,false,true)?),
            "apply"=>{
                let g=self.proposal.as_ref().context("Simule antes de aplicar.")?;
                return self.ask(g.action.clone(),&g.confirmation());
            }
            "review"=>self.draft=Some(paper::draft(&self.data,p,&self.data.projected(p))),
            "up"|"down"|"omit"|"apply_print"=>{
                let mut lines=self.review(v)?;
                if cmd=="apply_print"{
                    let a=paper::changes(&self.data,p,&self.data.projected(p),&lines)?;
                    return self.ask(a,"Gravar os horários, títulos e remoções permitidos na agenda? A ordem e os nomes das categorias ficam só na impressão.")
                }
                let i=pos()?;ensure!(i<lines.len(),"Linha inválida.");
                match cmd{
                    "omit"=>{ensure!(!lines[i].b.protected(),"Linha protegida.");lines.remove(i);}
                    "up" if i>0=>lines.swap(i,i-1),
                    "down" if i+1<lines.len()=>lines.swap(i,i+1),
                    _=>()
                }
                self.draft=Some(lines)
            }
            "print_today"=>{
                let previous=(self.date,self.kind);
                self.date=today();self.kind=0;
                let result=self.doc("print");
                (self.date,self.kind)=previous;
                return result
            }
            "pdf"|"print"|"backup"=>{
                if self.draft.is_some(){self.draft=Some(self.review(v)?)}
                return self.doc(cmd)
            }
            "restore"=>return Ok(json!({"document":"import","name":"entrada.db"})),
            "preview"=>return self.commit(Action::Preview(self.cache.join("entrada.db"))),
            _=>bail!("Ação desconhecida."),
        }
        self.view("")
    }
}
