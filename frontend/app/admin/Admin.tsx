'use client'
import {useState} from 'react'
import {request} from '../api'
import {Workspace,useActivity} from '../workspace'

type Rule = {id:number,en:string,ar:string,starts?:string,ends?:string,metric?:string,goal?:number}
type Dashboard = {
  seasons:Rule[]
  achievements:Rule[]
  admin:boolean
  users:{id:number,name:string,email:string,role:string,minor:boolean,suspended:boolean}[]
  questions:{id:number,title:string,approved:boolean,choices:string,correct:string,version:number}[]
  reports:{id:number,item:number,title:string,reason:string}[]
  games:{code:string,mode:string,expires:string}[]
  audit:{id:number,actor:number,operation:string,target:string,created:string}[]
  pool:{id:number,title:string}[]
  stats:{daily:number,users:number,games:number,jobs:number,tokens:number,failed:number}
}

export default function Admin({en}:{en:boolean}){
  const [data,setData]=useState<Dashboard>()
  const [page,setPage]=useState(0)
  const {run,status,busy}=useActivity(en)
  const t=(english:string,arabic:string)=>en?english:arabic
  const roles:Record<string,string> = {
    STUDENT:'طالب',TEACHER:'مدرّس',PARENT:'ولي أمر',CREATOR:'صانع محتوى',MODERATOR:'مشرف',ADMIN:'مدير'
  }
  const actions:Record<string,string> = {
    CREATE:t('Create','إنشاء'),EDIT:t('Edit','تعديل'),DELETE:t('Delete','حذف'),
    ROLE:t('Assign role','غيّر الصلاحية'),SUSPEND:t('Suspend','وقّف الحساب'),RESTORE:t('Restore','رجّع الحساب'),
    APPROVE:t('Approve','وافق'),HIDE:t('Unpublish','اسحب النشر'),RESOLVE:t('Resolve','اقفل البلاغ'),
    CANCEL:t('Cancel match','الغي الماتش'),LIMIT:t('Update daily limit','عدّل الحد اليومي'),
    RANKED:t('Add private question','ضيف سؤال سرّي'),REMOVE:t('Remove from competition','شيل من المسابقة')
  }
  function load(index:number){
    run(async()=>{
      setData(await request<Dashboard>('/api/admin?page='+index))
      setPage(index)
    },'')
  }
  function apply(operation:string,id:number,version=0,role?:string,code?:string){
    if(!window.confirm(actions[operation]+' · '+(code||id)+'?')) return
    run(async()=>{
      await request('/api/admin','POST',{operation,id,version,role,code})
      setData(await request<Dashboard>('/api/admin?page='+page))
    })
  }
  function editor(season:boolean,item?:Rule){
    const category=season?'SEASON':'ACHIEVEMENT'
    const path='/api/admin/rules'
    const metrics:Record<string,string>={
      MATCHES:t('Matches','الماتشات'),WINS:t('Ranked wins','مكسب في التصنيف'),
      XP:t('XP','نقط الخبرة'),DAYS:t('Active days','أيام اللعب')
    }
    return <details key={JSON.stringify(item)||category}>
      <summary>{item?(en?item.en:item.ar):actions.CREATE}</summary>
      <form onSubmit={event=>{
        event.preventDefault()
        const form=event.currentTarget
        const body=Object.fromEntries(new FormData(form))
        run(async()=>{
          await request(path,'POST',{...body,category,id:item?.id,goal:season?undefined:Number(body.goal)})
          setData(await request<Dashboard>('/api/admin?page='+page))
          form.reset()
        })
      }}>
        <label>{t('English name','الاسم بالإنجليزي')}<input dir="ltr" required maxLength={100} name="en" defaultValue={item?.en}/></label>
        <label>{t('Arabic name','الاسم بالعربي')}<input dir="rtl" required maxLength={100} name="ar" defaultValue={item?.ar}/></label>
        {season?<>
          <label>{t('First day (UTC)','أول يوم بالتوقيت العالمي')}<input required type="date" name="starts" defaultValue={item?.starts}/></label>
          <label>{t('Last day (UTC)','آخر يوم بالتوقيت العالمي')}<input required type="date" name="ends" defaultValue={item?.ends}/></label>
        </>:<>
          <label>{t('Measure','المقياس')}<select name="metric" defaultValue={item?.metric}>
            {Object.entries(metrics).map(([value,label])=><option key={value} value={value}>{label}</option>)}
          </select></label>
          <label>{t('Target','الهدف')}<input type="number" name="goal" min={1} max={2147483647} required defaultValue={item?.goal}/></label>
        </>}
        <div className="actions">
          <button className="control" type="submit" disabled={busy}>{t('Save','احفظ')}</button>
          {item && <button type="button" className="control" disabled={busy} onClick={()=>{
            if(!window.confirm(actions.DELETE+' · '+(en?item.en:item.ar)+'?'))return
            run(async()=>{
              await request(path+'/'+category+'/'+item.id,'DELETE')
              setData(await request<Dashboard>('/api/admin?page='+page))
            })
          }}>{actions.DELETE}</button>}
        </div>
      </form>
    </details>
  }
  const empty=<p>{t('No entries on this page.','مفيش بيانات في الصفحة دي.')}</p>
  return <Workspace en={en} title={t('Administration','الإدارة')}>
    <div className="actions">
      <button className="control" disabled={busy} onClick={()=>load(page)}>{t('Load dashboard','اعرض لوحة الإدارة')}</button>
      <a href="/studio">{t('Curriculum','المنهج')}</a>
      <a href="/rewards">{t('Seasons and achievements','المواسم والإنجازات')}</a>
    </div>
    <output>{status}</output>
    {data && <>
      <div className="actions">
        <button className="control" disabled={busy||page===0} onClick={()=>load(page-1)}>{t('Previous','السابق')}</button>
        <span>{page+1}</span>
        <button className="control" disabled={busy} onClick={()=>load(page+1)}>{t('Next','التالي')}</button>
      </div>
      {data.admin && <>
        <details><summary>{t('Seasons','المواسم')}</summary>
          <p>{t('Season dates cannot overlap.','تواريخ المواسم مينفعش تتداخل.')}</p>
          {editor(true)}
          {!data.seasons.length && empty}
          {data.seasons.map(item=>editor(true,item))}
        </details>
        <details><summary>{t('Achievements','الإنجازات')}</summary>
          {editor(false)}
          {!data.achievements.length && empty}
          {data.achievements.map(item=>editor(false,item))}
        </details>
      </>}
      {data.admin && <section>
        <h3>{t('Activity','النشاط')}</h3>
        <p>{t('Players','اللاعبين')} {data.stats.users} · {t('Matches','الماتشات')} {data.stats.games}</p>
        <p>{t('AI jobs','طلبات الذكاء الاصطناعي')} {data.stats.jobs} · {t('Failed','فشل')} {data.stats.failed} · {t('Tokens','وحدات الاستخدام')} {data.stats.tokens}</p>
        <form onSubmit={e=>{
          e.preventDefault()
          apply('LIMIT',Number(new FormData(e.currentTarget).get('daily')))
        }}>
          <label>{t('AI requests per player per day (0 disables generation)','طلبات كل لاعب في اليوم (صفر يوقف التوليد)')}
            <input name="daily" key={data.stats.daily} type="number" required min={0} max={100} defaultValue={data.stats.daily}/>
          </label>
          <button type="submit" disabled={busy} className="control">{actions.LIMIT}</button>
        </form>
      </section>}
      <details open><summary>{t('Open reports','البلاغات المفتوحة')}</summary>
        {!data.reports.length && empty}
        {data.reports.map(report=><section key={report.id}>
          <strong>#{report.item} {report.title}</strong><p>{report.reason}</p>
          <button className="control" disabled={busy} onClick={()=>apply('RESOLVE',report.id)}>{actions.RESOLVE}</button>
        </section>)}
      </details>
      <details><summary>{t('Public questions','الأسئلة المنشورة')}</summary>
        {!data.questions.length && empty}
        {data.questions.map(q=><section key={q.id}>
          <strong>#{q.id} {q.title}</strong><p dir="auto">{q.choices}</p>
          <p>{t('Correct options (from 0)','أرقام الإجابات الصح (من صفر)')} {q.correct}</p>
          <div className="actions">
            {data.admin && !q.approved && <button disabled={busy} className="control" onClick={()=>apply('APPROVE',q.id,q.version)}>
              {actions.APPROVE}
            </button>}
            <button className="control" disabled={busy} onClick={()=>apply('HIDE',q.id,q.version)}>{actions.HIDE}</button>
          </div>
        </section>)}
      </details>
      {data.admin && <>
        <details><summary>{t('Accounts and roles','الحسابات والصلاحيات')}</summary>
          {!data.users.length && empty}
          {data.users.map(user=><section key={user.id}>
            <strong>{user.name} · {user.email}</strong>
            {!user.minor && <form onSubmit={e=>{
              e.preventDefault()
              apply('ROLE',user.id,0,String(new FormData(e.currentTarget).get('role')))
            }}>
              <label>{t('Role','الصلاحية')}
                <select name="role" key={user.role} defaultValue={user.role}>
                  {Object.keys(roles).map(key=><option key={key} value={key}>{en?key:roles[key]}</option>)}
                </select>
              </label>
              <button disabled={busy} className="control" type="submit">{actions.ROLE}</button>
            </form>}
            {user.role!=='ADMIN' && <button disabled={busy} className="control" onClick={()=>apply(user.suspended?'RESTORE':'SUSPEND',user.id)}>
              {actions[user.suspended?'RESTORE':'SUSPEND']}
            </button>}
          </section>)}
        </details>
        <details><summary>{t('Active rooms','الغرف الشغالة')}</summary>
          {!data.games.length && empty}
          {data.games.map(game=><section key={game.code}>
            <p>{game.code} · {game.mode}</p>
            <button className="control" disabled={busy} onClick={()=>apply('CANCEL',0,0,undefined,game.code)}>{actions.CANCEL}</button>
          </section>)}
        </details>
        <details><summary>{t('Competition questions','أسئلة المسابقات')}</summary>
          <p>{t('Use new, confidential questions only. These questions may appear in ranked matches.','حط أسئلة جديدة وسرّية بس. الأسئلة دي ممكن تظهر في ماتشات التصنيف.')}</p>
          <form onSubmit={event=>{
            event.preventDefault()
            const form=event.currentTarget
            const data=new FormData(form)
            const options=data.getAll('option').map(value=>String(value).trim())
            const answers=data.getAll('correct').map(Number)
            if(!answers.length){
              window.alert(t('Select at least one correct option.','اختار إجابة صح واحدة على الأقل.'))
              return
            }
            run(async()=>{
              await request('/api/admin/ranked','POST',{title:data.get('title'),subject:data.get('subject'),scopeId:Number(data.get('scopeId'))||undefined,options,answers})
              form.reset()
              setData(await request<Dashboard>('/api/admin?page='+page))
            })
          }}>
            <label>{t('Private question','سؤال سرّي')}<textarea dir="auto" name="title" required maxLength={500}/></label>
            <label>{t('Curriculum ID (optional)','رقم المنهج (اختياري)')}<input type="number" min="1" name="scopeId"/></label>
            <label>{t('Subject code in uppercase English letters','رمز المادة بحروف إنجليزي كبيرة')}<input name="subject" dir="ltr" required pattern="[A-Z]{1,40}"/></label>
            {[0,1,2,3].map(i=><div key={i} className="actions">
              <label>{t('Option','اختيار')} {i+1}<input name="option" dir="auto" required maxLength={200}/></label>
              <label><input type="checkbox" name="correct" value={i}/>{t('Correct','صح')}</label>
            </div>)}
            <button className="control" type="submit" disabled={busy}>{t('Add private question','ضيف سؤال سرّي')}</button>
          </form>
          {!data.pool.length && empty}
          {data.pool.map(item=><section key={item.id}>
            <p>{item.title}</p>
            <button className="control" disabled={busy} onClick={()=>apply('REMOVE',item.id)}>{actions.REMOVE}</button>
          </section>)}
        </details>
        <details><summary>{t('Audit history','سجل التغييرات')}</summary>
          {!data.audit.length && empty}
          {data.audit.map(log=><p key={log.id}>
            {new Date(log.created).toLocaleString(en?'en':'ar-EG')} · #{log.actor} · {actions[log.operation]} · {log.target}
          </p>)}
        </details>
      </>}
    </>}
  </Workspace>
}
