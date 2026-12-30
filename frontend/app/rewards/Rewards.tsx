'use client'
import { useEffect,useState } from 'react'
import { Workspace,useActivity } from '../workspace'
import { request } from '../api'

type Summary={matches:number,xp:number,rating:number,wins:number,days:number,coins:number,items:string[]}
type Entry={name:string,avatar:string,rating:number}

export default function Rewards({en}:{en:boolean}){
  const [summary,setSummary]=useState<Summary>()
  const [board,setBoard]=useState<Entry[]>([])
  const [period,setPeriod]=useState('WEEK')
  const {run,status,busy}=useActivity(en)
  const labels=en?['Matches','XP','Rating','Ranked wins','Active days','Coins','Level']:
    ['الماتشات','نقط الخبرة','التقييم','مكسب في التصنيف','أيام اللعب','عملات','المستوى']
  useEffect(()=>{
    let current=true
    run(async()=>{
      const [stats,entries]=await Promise.all([request<Summary>('/api/rewards'),request<Entry[]>('/api/rewards/board?period='+period)])
      if(current){setSummary(stats);setBoard(entries)}
    },'')
    return ()=>{current=false}
  },[period])
  return <Workspace en={en} title={en?'Your season':'موسمك'}>
    <p role="status">{status}</p>
    {summary && <>
      <dl className="grid grid-cols-2 md:grid-cols-4 gap-4">
        {[summary.matches,summary.xp,summary.rating,summary.wins,summary.days,summary.coins,1+Math.floor(summary.xp/1000)].map((value,i)=>
          <div key={i} className="rounded-2xl border p-4"><dt>{labels[i]}</dt><dd className="text-3xl font-bold">{value}</dd></div>)}
      </dl>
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
      <option value="QUARTER">{en?'This season':'الموسم ده'}</option>
      <option value="YEAR">{en?'This year':'السنة دي'}</option>
    </select>
    <ol>{board.map((entry,index)=><li key={index} className="flex justify-between p-3 border-b">
      <span>{index+1} · {entry.avatar} {entry.name}</span><strong>{entry.rating}</strong>
    </li>)}</ol>
    {!busy && summary && board.length===0 && <p>{en?'No public competitors yet.':'لسه مفيش لاعبين ظاهرين.'}</p>}
  </Workspace>
}
