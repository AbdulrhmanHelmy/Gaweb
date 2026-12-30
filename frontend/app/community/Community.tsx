'use client'
import { useState } from 'react'
import { request } from '../api'
import { Workspace, useActivity } from '../workspace'
import Classes from './Classes'

type Entry = {id:number,title:string,creator?:string,saved:boolean,stars:number|null,average:number|null,reaction:string|null,recent:number}
type Person = {id:number,name:string,avatar:string,follows:boolean,requested:boolean,incoming:boolean,blocked:boolean}
const api='/api/community'

export default function Community({en}:{en:boolean}){
  const t=(english:string,arabic:string)=>en?english:arabic
  const [entries,setEntries]=useState<Entry[]>()
  const [people,setPeople]=useState<Person[]>()
  const [query,setQuery]=useState('')
  const [filter,setFilter]=useState('')
  const [page,setPage]=useState(0)
  const {run,busy,status}=useActivity(en)
  const empty=t('Nothing here yet','لسه مفيش حاجة هنا')
  async function refresh(index:number){
    const q='?q='+encodeURIComponent(query)
    const [items,users]=await Promise.all([
      request<Entry[]>(api+q+'&page='+index+filter),request<Person[]>(api+'/people'+q)
    ])
    setEntries(items)
    setPeople(users)
    setPage(index)
  }
  function update(path:string,body:unknown){
    run(async()=>{await request(api+path,'PUT',body);await refresh(page)})
  }
  return <Workspace en={en} title={t('Community','المجتمع')}>
    <Classes en={en}/>
    <h2>{t('Trending this week','الأشهر الأسبوع ده')}</h2>
    <output aria-live="polite">{status}</output>
    <form onSubmit={event=>{event.preventDefault();run(()=>refresh(0))}}>
      <label>{t('Title or creator','العنوان أو اسم صانع المحتوى')}
        <input maxLength={60} value={query} onChange={e=>setQuery(e.target.value)}/>
      </label>
      <label>{t('Show','اعرض')}<select value={filter} onChange={e=>setFilter(e.target.value)}>
        <option value="">{t('All public content','كل المحتوى العام')}</option>
        <option value="&saved=true">{t('Bookmarks','المحفوظات')}</option>
        <option value="&following=true">{t('Following','اللي بتابعهم')}</option>
      </select></label>
      <button type="submit" className="control" disabled={busy}>{t('Explore','استكشف')}</button>
    </form>
    {entries?.length===0 && <p>{empty}</p>}
    {entries?.map(entry=>{
      const review=(change:Partial<Entry>)=>update('/items/'+entry.id,{saved:entry.saved,stars:entry.stars,reaction:entry.reaction,...change})
      return <details key={entry.id}>
        <summary><bdi>{entry.title}</bdi> · {entry.creator || t('Anonymous','من غير اسم')} · ★ {entry.average?.toFixed(1)??'—'}</summary>
        <p>#{entry.id} · {t('Active this week','نشط الأسبوع ده')} {entry.recent}</p>
        <div className="actions">
          <button className="control" disabled={busy} aria-pressed={entry.saved} onClick={()=>review({saved:!entry.saved})}>{t('Bookmark','احفظ')}</button>
          {['👏','🔥','💡'].map(icon=><button className="control" disabled={busy} key={icon} aria-pressed={icon===entry.reaction} onClick={()=>review({reaction:icon===entry.reaction?null:icon})}>{icon}</button>)}
          <label>{t('Your rating','تقييمك')}<select disabled={busy} value={entry.stars??''} onChange={e=>review({stars:Number(e.target.value)||null})}>
            <option value="">—</option>{[1,2,3,4,5].map(n=><option key={n} value={n}>★ {n}</option>)}
          </select></label>
          <button className="control" disabled={busy} onClick={()=>run(async()=>{await request('/api/content/'+entry.id+'/copy','POST')},t('Draft copied to Studio','نسخنا مسودة في الاستوديو'))}>{t('Copy if allowed','انسخ لو مسموح')}</button>
        </div>
        <form className="mt-6" onSubmit={event=>{
          event.preventDefault()
          const form=event.currentTarget
          const reason=new FormData(form).get('reason')
          run(async()=>{await request(api+'/items/'+entry.id+'/report','POST',{reason});form.reset()},t('Report sent','بعتنا البلاغ'))
        }}>
          <label>{t('Reason for report','سبب البلاغ')}<input required name="reason" maxLength={500}/></label>
          <button className="control" disabled={busy} type="submit">{t('Report','بلّغ')}</button>
        </form>
      </details>
    })}
    {entries && <div className="actions">
      <button className="control" disabled={busy||!page} onClick={()=>run(()=>refresh(page-1))}>{t('Previous','السابق')}</button>
      <button className="control" disabled={busy||entries.length<40} onClick={()=>run(()=>refresh(page+1))}>{t('Next','التالي')}</button>
    </div>}
    {people && <section>
      <h2>{t('Public profiles','الحسابات العامة')}</h2>
      <p>{t('Adult public profiles can follow people and become friends by mutual request.','الكبار اللي حسابهم عام يقدروا يتابعوا بعض ويبقوا أصحاب لما الاتنين يوافقوا.')}</p>
      {!people.length && empty}
      {people.map(person=>{
        const connect=(change:Partial<Person>)=>update('/people/'+person.id,{requested:person.requested,blocked:person.blocked,follows:person.follows,...change})
        return <div key={person.id} className="actions my-4">
          <bdi>{person.avatar} {person.name} #{person.id}</bdi>
          {!person.blocked && <>
            <button className="control" disabled={busy} aria-pressed={person.follows} onClick={()=>connect({follows:!person.follows})}>{person.follows?t('Unfollow','إلغاء المتابعة'):t('Follow','تابع')}</button>
            <button className="control" disabled={busy} aria-pressed={person.requested} onClick={()=>connect({requested:!person.requested})}>
              {person.requested?(person.incoming?t('Unfriend','شيل من الأصحاب'):t('Withdraw request','الغِ الطلب')):(person.incoming?t('Accept friendship','اقبل الصداقة'):t('Add friend','ضيف صاحب'))}
            </button>
          </>}
          <button className="control" disabled={busy} onClick={()=>connect({blocked:!person.blocked})}>{person.blocked?t('Unblock','فك الحظر'):t('Block','احظر')}</button>
        </div>
      })}
    </section>}
  </Workspace>
}
