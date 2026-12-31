'use client'
import { useEffect,useState } from 'react'
import { Workspace,useActivity } from '../workspace'
import { request } from '../api'

type Badge={ar:string,en:string,metric:'MATCHES'|'WINS'|'XP'|'DAYS',goal:number}
type Season={id:number,ar:string,en:string,starts:string,ends:string}
type League='BRONZE'|'SILVER'|'GOLD'|'DIAMOND'
type Summary={league:League,seasonLeague:League,seasonRating:number,activeSeason:number|null,streak:number,timeZone:string,multiplayerAllowed:boolean,matches:number,xp:number,rating:number,wins:number,days:number,coins:number,items:string[],
  badges:Badge[],seasons:Season[],subjects:string[],profile:{country:string|null,grade:number|null}}
type Entry={name:string,avatar:string,rating:number}

export default function Rewards({en}:{en:boolean}){
  const [summary,setSummary]=useState<Summary>()
  const [board,setBoard]=useState<Entry[]>([])
  const [period,setPeriod]=useState('WEEK')
  const [filters,setFilters]=useState('')
  const [refresh,setRefresh]=useState(0)
  const t=(english:string,arabic:string)=>en?english:arabic
  const leagues:Record<League,string>={
    BRONZE:t('Bronze','برونزي'),SILVER:t('Silver','فضي'),GOLD:t('Gold','دهبي'),DIAMOND:t('Diamond','ماسي')
  }
  const currentSeason=summary?.seasons.find(s=>s.id===summary.activeSeason)
  const {run,status,busy}=useActivity(en)
  const labels=en?['Matches','XP','Rating','Ranked wins','Active days','Coins','Level']:
    ['الماتشات','نقط الخبرة','التقييم','مكسب في التصنيف','أيام اللعب','عملات','المستوى']
  useEffect(()=>{
    let current=true
    run(async()=>{
      const range=period.startsWith('season-')?'YEAR&season='+period.slice(7):period
      const [stats,entries]=await Promise.all([request<Summary>('/api/rewards'),request<Entry[]>('/api/rewards/board?period='+range+filters)])
      if(current){setSummary(stats);setBoard(entries)}
    },'')
    return ()=>{current=false}
  },[period,filters,refresh])
  return <Workspace en={en} title={en?'Your season':'موسمك'}>
    <p role="status">{status}</p>
    {summary && <>
      {!summary.multiplayerAllowed && <p>{t('Multiplayer is disabled. Your guardian can change this in Community.','اللعب الجماعي مقفول. ولي أمرك يقدر يغيّر ده من المجتمع.')}</p>}
      <dl className="grid grid-cols-2 md:grid-cols-4 gap-4">
        {[summary.matches,summary.xp,summary.rating,summary.wins,summary.days,summary.coins,1+Math.floor(summary.xp/1000)].map((value,i)=>
          <div key={i} className="rounded-2xl border p-4"><dt>{labels[i]}</dt><dd className="text-3xl font-bold">{value}</dd></div>)}
      </dl>
      <section>
        <h3>{t('League','الدوري')} · {leagues[summary.league]} · {summary.rating}</h3>
        <p>{t('Silver from 1000, Gold from 1100, Diamond from 1300.','الفضي من ١٠٠٠، الدهبي من ١١٠٠، والماسي من ١٣٠٠.')}</p>
        {currentSeason && <p>{en?currentSeason.en:currentSeason.ar} · {leagues[summary.seasonLeague]} · {summary.seasonRating}</p>}
        <h3>{t('Consecutive active days','أيام اللعب المتواصلة')} · {summary.streak}</h3>
        <form onSubmit={e=>{
          e.preventDefault()
          const timeZone=new FormData(e.currentTarget).get('zone')
          run(async()=>{
            await request('/api/rewards/time-zone','PUT',{timeZone})
            setRefresh(n=>n+1)
          })
        }}>
          <label>{t('Time zone for daily activity','المنطقة الزمنية لحساب أيام اللعب')}
            <select key={summary.timeZone} name="zone" defaultValue={summary.timeZone} dir="ltr">
              {Array.from(new Set([summary.timeZone,'UTC',...Intl.supportedValuesOf('timeZone')])).map(zone=><option key={zone}>{zone}</option>)}
            </select>
          </label>
          <button className="control" disabled={busy} type="submit">{t('Save time zone','احفظ المنطقة الزمنية')}</button>
        </form>
      </section>
      <h3>{t('Achievements','الإنجازات')}</h3>
      <div className="grid sm:grid-cols-2 gap-3">
        {summary.badges.map((badge,i)=>{
          const value=summary[badge.metric.toLowerCase() as 'matches'|'wins'|'xp'|'days']
          return <div key={i} className="rounded-2xl border p-4">
            {value>=badge.goal?'🏆 ':''}{en?badge.en:badge.ar} · <bdi>{value}/{badge.goal}</bdi>
            <progress className="block w-full" value={Math.min(value,badge.goal)} max={badge.goal} aria-label={en?badge.en:badge.ar}/>
          </div>
        })}
      </div>
      <details>
        <summary>{t('Optional ranking profile','بيانات الترتيب الاختيارية')}</summary>
        <p>{t('These filters apply to your public rankings. Clear both fields to opt out.','البيانات دي بتحدد ترتيبك العام. امسح الخانتين لو مش عايز تشارك.')}</p>
        <form onSubmit={e=>{
          e.preventDefault()
          const values=new FormData(e.currentTarget)
          run(async()=>{
            await request('/api/rewards/profile','PUT',{country:String(values.get('country')).toUpperCase()||null,grade:Number(values.get('grade'))||null})
            setRefresh(n=>n+1)
          })
        }}>
          <label>{t('Country code, e.g. EG','رمز البلد زي EG')}<input name="country" pattern="[A-Za-z]{2}" maxLength={2} defaultValue={summary.profile.country??''}/></label>
          <label>{t('Grade (1–12)','الصف الدراسي (١–١٢)')}<input type="number" name="grade" min={1} max={12} defaultValue={summary.profile.grade??''}/></label>
          <button className="control" type="submit" disabled={busy}>{t('Save','احفظ')}</button>
        </form>
      </details>
      <h3>{en?'Choose an avatar · 10 coins each':'اختار صورة · الواحدة بـ ١٠ عملات'}</h3>
      {['🌙','🦅','💎'].map(item=><button className="control" key={item} disabled={busy||(!summary.items.includes(item)&&summary.coins<10)}
        onClick={()=>run(async()=>{
          await request('/api/rewards','POST',{item})
          setSummary(await request<Summary>('/api/rewards'))
        })}>{item} {summary.items.includes(item)?(en?'Wear':'استخدم'):(en?'Unlock':'افتح')}</button>)}
    </>}
    <h3>{en?'Ranked leaderboard':'ترتيب المنافسين'}</h3>
    <select aria-label={en?'Period':'الفترة'} value={period} onChange={event=>setPeriod(event.target.value)}>
      <option value="WEEK">{en?'This week':'الأسبوع ده'}</option>
      <option value="QUARTER">{en?'This quarter':'الربع ده'}</option>
      <option value="YEAR">{en?'This year':'السنة دي'}</option>
      {summary?.seasons.map(s=><option key={s.id} value={'season-'+s.id}>{en?s.en:s.ar} · {s.starts} – {s.ends}</option>)}
    </select>
    <form className="my-5 md:grid-cols-4 items-end" onSubmit={e=>{
      e.preventDefault()
      const values=new FormData(e.currentTarget)
      const params=new URLSearchParams()
      values.forEach((v,k)=>{if(v)params.set(k,k==='country'?String(v).toUpperCase():String(v))})
      setFilters('&'+params.toString())
    }}>
      <label>{t('Country','البلد')}<input name="country" pattern="[A-Za-z]{2}" maxLength={2} placeholder="EG"/></label>
      <label>{t('Grade','الصف')}<input name="grade" type="number" min={1} max={12}/></label>
      <label>{t('Subject','المادة')}<select name="subject">
        <option value="">{t('All subjects','كل المواد')}</option>
        {summary?.subjects.map(s=><option key={s} value={s}>{s==='MATH'?t('Math','رياضيات'):s}</option>)}
      </select></label>
      <label><input type="checkbox" name="friends" value="true"/>{t('Friends only','أصحابي بس')}</label>
      <button type="submit" className="control" disabled={busy}>{t('Filter','فلتر')}</button>
    </form>
    <ol>{board.map((entry,index)=><li key={index} className="flex justify-between p-3 border-b">
      <span>{index+1} · {entry.avatar} {entry.name}</span><strong>{entry.rating}</strong>
    </li>)}</ol>
    {!busy && summary && board.length===0 && <p>{en?'No public competitors yet.':'لسه مفيش لاعبين ظاهرين.'}</p>}
  </Workspace>
}
