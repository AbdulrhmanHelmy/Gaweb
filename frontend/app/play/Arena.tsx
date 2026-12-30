'use client'
import { useState,useEffect,useRef } from 'react'
import { request } from '../api'
import { Workspace,useActivity } from '../workspace'

type Player={player:number,ready:boolean,score:number,turn:number,finished:boolean}
type Room={teams?:number[],mode:string,players:Player[],host:boolean,turn?:number,total:number,countdown:number,remaining:number,
  title?:string,options?:string[],back?:number[],finished:boolean,correct?:boolean,bot?:number}
type Match={code:string,mode:string,score:number,finished:boolean}

export default function Arena({en}:{en:boolean}){
  const t=(english:string,arabic:string)=>en?english:arabic
  const modes:Record<string,string>={
    CLASSIC:t('Classic quiz','اختبار عادي'),RANKED:t('Ranked duel','تحدي تصنيف'),FRIENDLY:t('Friendly duel','تحدي ودّي'),
    BOT:t('Simulated opponent','خصم افتراضي'),SPEED:t('Speed run','سباق الوقت'),SURVIVAL:t('Survival','البقاء'),
    TEAM:t('Team battle','معركة الفرق'),ROYALE:t('Battle royale','آخر واحد واقف'),ROOM:t('Private room','أوضة خاصة'),
    DAILY:t('Daily challenge','تحدي النهارده'),TOURNAMENT:t('Tournament','بطولة'),ADVENTURE:t('Adventure','مغامرة'),
    CARDS:t('Flashcards','كروت مراجعة'),EXAM:t('Exam','امتحان'),ASYNC:t('Async challenge','تحدي في وقتك')
  }
  const [code,setCode]=useState('')
  const [room,setRoom]=useState<Room>()
  const [matches,setMatches]=useState<Match[]>([])
  const [invite,setInvite]=useState('')
  const [feedback,setFeedback]=useState('')
  const [mode,setMode]=useState('CLASSIC')
  const {run,busy,status}=useActivity(en)
  const [sound,setSound]=useState(false)
  const audio=useRef<AudioContext|null>(null)
  const api='/api/games'
  const path=api+'/'+code
  const allDone=room?.finished && room.players.every(player=>player.finished)
  useEffect(()=>{
    const link=new URLSearchParams(location.search).get('room')
    if(link) setInvite(link)
    if(!code) run(async()=>setMatches(await request<Match[]>(api+'/history')),'')
    return ()=>{audio.current?.close();audio.current=null}
  },[code])
  function update(next:Room){
    setRoom(next)
    if(next.correct!==undefined){
      setFeedback(next.correct?t('Correct!','عاش! صح'):t('Missed','فاتتك'))
      if(sound && audio.current){
        const ctx=audio.current
        const tone=ctx.createOscillator()
        const gain=ctx.createGain()
        tone.frequency.value=next.correct?680:190
        gain.gain.value=.06
        gain.gain.exponentialRampToValueAtTime(.001,ctx.currentTime+.14)
        tone.connect(gain).connect(ctx.destination)
        tone.start()
        tone.stop(ctx.currentTime+.15)
      }
    }
  }
  useEffect(()=>{
    if(!code || busy || allDone) return
    let live=true
    let pending=false
    async function poll(){
      if(pending || !live) return
      pending=true
      try{
        const state=await request<Room>(path)
        if(live) update(state)
      } catch {
        if(live) setFeedback(t('Room unavailable. Retrying…','مش قادرين نوصل للأوضة. بنحاول تاني…'))
      } finally {pending=false}
    }
    const socket=new WebSocket((location.protocol==='https:'?'wss://':'ws://')+location.host+'/api/live/'+code)
    socket.onmessage=poll
    const timer=setInterval(poll,2000)
    poll()
    return ()=>{live=false;clearInterval(timer);socket.close()}
  },[code,busy,allDone,sound])
  function enter(id:string){
    setRoom(undefined)
    setFeedback('')
    setCode(id)
  }
  function action(name:string){
    run(async()=>{
      await request(path+'/'+name,'POST')
      if(name==='cancel') enter('')
    },'')
  }
  const share=code?location.origin+'/play?room='+code:''
  const points=t('points','نقطة')
  return <Workspace en={en} title={t('Play arena','ساحة اللعب')}>
    <output>{status}</output>
    <label><input type="checkbox" checked={sound} onChange={e=>{
      if(e.target.checked) audio.current??=new AudioContext()
      setSound(e.target.checked)
    }}/>{t('Sound effects','مؤثرات صوتية')}</label>
    {code ? <>
      <div className="actions">
        <button className="control" onClick={()=>enter('')}>{t('Back to games','ارجع للألعاب')}</button>
        {room?.host && !room.finished && <button className="control" disabled={busy} onClick={()=>action('cancel')}>{t('Cancel game','إلغاء اللعبة')}</button>}
      </div>
      <output aria-live="polite">{feedback}</output>
      {room && <>
        <h2>{modes[room.mode]}</h2>
        {room.mode==='ASYNC' && room.host && <button className="control" onClick={()=>run(async()=>navigator.clipboard.writeText(share))}>{t('Copy invite link','انسخ لينك الدعوة')}</button>}
        {room.turn===undefined ? <section>
          <label>{t('Room code','كود الأوضة')}<input readOnly value={code} dir="ltr"/></label>
          <div className="actions mt-4">
            {room.mode!=='RANKED' && <button className="control" onClick={()=>run(async()=>navigator.clipboard.writeText(share))}>{t('Copy invite link','انسخ لينك الدعوة')}</button>}
            <button className="control" disabled={busy} onClick={()=>action('ready')}>{t('Ready','جاهز')}</button>
            {room.host && <button className="control" disabled={busy || room.players.length<2 || !room.players.every(p=>p.ready)} onClick={()=>action('start')}>{t('Start match','ابدأ الماتش')}</button>}
          </div>
        </section>:room.finished?<h2>{t('Results','النتيجة')}</h2>:room.countdown>0?<h2>{t('Starting in','هنبدأ كمان')} {room.countdown}</h2>:room.options && <section key={room.turn}>
          <div className="actions justify-between">
            <strong>{room.turn+1} / {room.total}</strong>
            <strong className="text-amber-300">{room.remaining} {t('seconds','ثانية')}</strong>
          </div>
          <h2 dir="auto">{room.title}</h2>
          {room.back && <details><summary>{t('Flip card','اقلب الكارت')}</summary>{room.back.map(i=>room.options![i]).join(' · ')}</details>}
          <form onSubmit={e=>{
            e.preventDefault()
            const choices=new FormData(e.currentTarget).getAll('option').map(Number)
            run(async()=>update(await request<Room>(path,'POST',{turn:room.turn,choices})),'')
          }}>
            {room.options.map((option,i)=><label key={i} className="control" dir="auto"><input name="option" type="checkbox" value={i}/>{option}</label>)}
            <button type="submit" className="control" disabled={busy}>{t('Lock answer','ثبّت إجابتك')}</button>
          </form>
        </section>}
        <section>
          {room.teams && <h3>{t('Gold','دهبي')} {room.teams[0]} · {t('Blue','أزرق')} {room.teams[1]}</h3>}
          {room.players.map((player,i)=><div key={player.player} className="actions justify-between py-3">
            <strong>{t('Player','لاعب')} {player.player} {room.mode==='TEAM' && (i%2?t('Blue','أزرق'):t('Gold','دهبي'))}</strong>
            {room.turn===undefined?(player.ready?t('Ready','جاهز'):t('Waiting','مستني')):player.score+' '+points}
          </div>)}
          {room.bot!==undefined && <div>{modes.BOT} · {room.bot} {points}</div>}
        </section>
      </>}
    </> : <>
      <section>
        <form onSubmit={e=>{
          e.preventDefault()
          const data=new FormData(e.currentTarget)
          const questions=String(data.get('questions')).split(',').map(Number)
          const seconds=Number(data.get('seconds'))
          run(async()=>enter(await request<string>(api,'POST',{mode,questions,seconds})),'')
        }}>
          <label>{t('Game mode','طريقة اللعب')}<select value={mode} onChange={e=>setMode(e.target.value)}>
            {Object.entries(modes).map(([id,label])=><option key={id} value={id}>{label}</option>)}
          </select></label>
          <label hidden={mode==='RANKED'}>{t('Time in seconds','الوقت بالثواني')}<input name="seconds" type="number" defaultValue={20} min={5} max={120} required/></label>
          <label hidden={['RANKED','DAILY'].includes(mode)}>{t('Approved public question IDs separated by commas','أرقام الأسئلة العامة المعتمدة وبينها فاصلة إنجليزي')}<input dir="ltr" name="questions" defaultValue="4,5,6" required pattern="[0-9]+(,[0-9]+)*"/></label>
          <button type="submit" disabled={busy} className="control">{mode==='RANKED'?t('Find opponent','دوّر على منافس'):t('Play','العب')}</button>
        </form>
      </section>
      <section>
        <form onSubmit={e=>{
          e.preventDefault()
          run(async()=>{await request(api+'/'+encodeURIComponent(invite)+'/join','POST');enter(invite)},'')
        }}>
          <label>{t('Room code','كود الأوضة')}<input required value={invite} pattern="[0-9a-fA-F\-]{36}" dir="ltr" onChange={e=>setInvite(e.target.value.trim())}/></label>
          <button type="submit" className="control" disabled={busy}>{t('Join room','ادخل الأوضة')}</button>
        </form>
      </section>
      <h2>{t('Match history','ماتشاتك')}</h2>
      {!matches.length && !busy && t('No matches yet','لسه ملعبتش')}
      {matches.map(match=><section key={match.code}>
        <div className="actions justify-between">
          {modes[match.mode]} · {match.score} {points}
          <button className="control" onClick={()=>enter(match.code)}>{match.finished?t('Results','النتيجة'):t('Resume','كمّل')}</button>
        </div>
      </section>)}
    </>}
  </Workspace>
}


