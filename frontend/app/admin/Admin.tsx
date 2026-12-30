'use client'
import {useState} from 'react'
import {request} from '../api'
import {Workspace,useActivity} from '../workspace'

type Dashboard = {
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
    ROLE:t('Assign role','غيّر الصلاحية'),SUSPEND:t('Suspend','وقّف الحساب'),RESTORE:t('Restore','رجّع الحساب'),
    APPROVE:t('Approve','وافق'),HIDE:t('Unpublish','اسحب النشر'),RESOLVE:t('Resolve','اقفل البلاغ'),
    CANCEL:t('Cancel match','الغي الماتش'),LIMIT:t('Update daily limit','عدّل الحد اليومي'),
    INCLUDE:t('Add to competition','ضيف للمسابقة'),REMOVE:t('Remove from competition','شيل من المسابقة')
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
            {data.admin && <button disabled={busy} className="control" onClick={()=>apply(q.approved?'INCLUDE':'APPROVE',q.id,q.version)}>
              {q.approved?actions.INCLUDE:actions.APPROVE}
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
