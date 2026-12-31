'use client'
import QuestionMedia from '../QuestionMedia'
import { useState,useEffect,useRef } from 'react'
import { request } from '../api'
import { Workspace,useActivity } from '../workspace'

type Player={player:number,ready:boolean,score:number,turn:number,finished:boolean}
type Room={spectator?:boolean,math?:string,image?:string,teams?:number[],mode:string,players:Player[],host:boolean,turn?:number,total:number,countdown:number,remaining:number,
  bracket?:number[][],champion?:number,waiting?:boolean,accuracy?:number,cleared?:number,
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
  const [offline,setOffline]=useState(false)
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
    if(link){sessionStorage.removeItem('activeRoom');setInvite(link)}
    const saved=sessionStorage.getItem('activeRoom')
    if(!code && saved && !link) setCode(saved)
    else if(!code) run(async()=>setMatches(await request<Match[]>(api+'/history')),'')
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
        if(live){setOffline(false);update(state)}
      } catch(error) {
        if(!live) return
        if(error instanceof Error && ['401','403','404','410'].includes(error.message)){
          enter('')
          setFeedback(t('Room closed or access denied.','الأوضة اتقفلت أو مش مسموحلك تدخل.'))
          return
        }
        setOffline(true)
      } finally {pending=false}
    }
    let socket:WebSocket
    let retry:number
    function connect(){
      socket=new WebSocket((location.protocol==='https:'?'wss://':'ws://')+location.host+'/api/live/'+code)
      socket.onmessage=poll
      socket.onclose=()=>{if(live) retry=window.setTimeout(connect,3000)}
    }
    connect()
    window.addEventListener('online',poll)
    const timer=setInterval(poll,2000)
    poll()
    return ()=>{live=false;clearInterval(timer);clearTimeout(retry);window.removeEventListener('online',poll);socket.close()}
  },[code,busy,allDone,sound])
  function enter(id:string){
    setRoom(undefined)
    setFeedback('')
    setOffline(false)
    if(id) sessionStorage.setItem('activeRoom',id)
    else sessionStorage.removeItem('activeRoom')
    history.replaceState(null,'','/play')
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
    <output aria-live="polite">{offline?t('Room unavailable. Retrying…','مش قادرين نوصل للأوضة. بنحاول تاني…'):feedback}</output>
    <label><input type="checkbox" checked={sound} onChange={e=>{
      if(e.target.checked) audio.current??=new AudioContext()
      setSound(e.target.checked)
    }}/>{t('Sound effects','مؤثرات صوتية')}</label>
    {code ? <>
      <div className="actions">
        <button className="control" disabled={busy} onClick={()=>enter('')}>{t('Back to games','ارجع للألعاب')}</button>
        {!room?.spectator && room?.host && !room.finished && <button className="control" disabled={busy} onClick={()=>action('cancel')}>{t('Cancel game','إلغاء اللعبة')}</button>}
      </div>

      {room && <>
        <h2>{modes[room.mode]}</h2>
        {room.accuracy!==undefined && <p>{t('Simulated accuracy','دقة الخصم الافتراضي')} {room.accuracy}%</p>}
        {room.cleared!==undefined && <section>
          <h3>{t('Levels cleared','المراحل اللي خلصتها')} {room.cleared} / {room.total}</h3>
          <progress className="w-full accent-amber-400" max={room.total} value={room.cleared}/>
        </section>}
        {room.bracket && <section>
          <h3>{t('Knockout bracket','أدوار خروج المغلوب')}</h3>
          <p>{t('One question per round. Ties favour the first player in each randomly seeded pair.','سؤال واحد في كل دور. في التعادل بيكسب أول لاعب في كل ثنائي حسب القرعة.')}</p>
          {room.bracket.map((round,index)=><div className="actions my-3" key={index}>
            <strong>{round.length===1?t('Champion','البطل'):t('Round ','الدور ')+(index+1)}</strong>
            {round.filter((_,i)=>i%2===0).map((id,i)=><div key={id} className="rounded-xl bg-violet-900 p-3">
              #{id} {round[i*2+1]?' × #'+round[i*2+1]:round.length>1?t('Bye','تأهل مباشر'):''}
            </div>)}
          </div>)}
          {room.waiting && <p>{t('Waiting for this round to end','مستنيين الدور يخلص')}</p>}
        </section>}
        {!room.spectator && room.finished && !['RANKED','DAILY'].includes(room.mode) && <button className="control" disabled={busy}
          onClick={()=>run(async()=>enter(await request<string>(path+'/rematch','POST')),'')}>
          {room.mode==='ADVENTURE' && room.cleared!==room.total?t('Retry from checkpoint','كمّل من آخر مرحلة'):t('Rematch','العب تاني')}
        </button>}
        {room.mode==='ASYNC' && room.host && <button className="control" onClick={()=>run(async()=>navigator.clipboard.writeText(share))}>{t('Copy invite link','انسخ لينك الدعوة')}</button>}
        {room.spectator ? <section>
          <h3>{t('Watching live','بتتفرّج مباشر')}</h3>
          {room.finished?t('Results','النتيجة'):room.turn===undefined?t('Waiting for players','مستنيين اللاعيبة'):
            room.countdown>0?t('Starting in','هنبدأ كمان')+' '+room.countdown:
            <bdi>{Math.min(room.turn+1,room.total)} / {room.total} · {room.remaining} {t('seconds','ثانية')}</bdi>}
        </section>:room.turn===undefined ? <section>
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
          <QuestionMedia data={room} en={en}/>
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
          const questions=data.has('questions')?String(data.get('questions')).split(',').map(Number):[]
          const seconds=Number(data.get('seconds')??20)
          run(async()=>enter(await request<string>(api,'POST',{mode,questions,seconds,difficulty:data.get('difficulty')})),'')
        }}>
          <label>{t('Game mode','طريقة اللعب')}<select value={mode} onChange={e=>setMode(e.target.value)}>
            {Object.entries(modes).map(([id,label])=><option key={id} value={id}>{label}</option>)}
          </select></label>
          {mode==='BOT' && <label>{t('Opponent difficulty','صعوبة الخصم')}<select name="difficulty" defaultValue="MEDIUM">
            <option value="EASY">{t('Easy','سهل')} · 35%</option>
            <option value="MEDIUM">{t('Medium','متوسط')} · 65%</option>
            <option value="HARD">{t('Hard','صعب')} · 90%</option>
          </select></label>}
          {mode==='ADVENTURE' && <p>{t('Clear each level to save your progress. Use the same question sequence to resume.','كل مرحلة بتعدّيها بتتحفظ. اختار نفس الأسئلة بنفس الترتيب عشان تكمّل.')}</p>}
          {mode==='TOURNAMENT' && <p>{t('Add one question per knockout round. Four players need two questions, eight need three.','ضيف سؤال لكل دور. أربع لاعيبة محتاجين سؤالين، وتمانية محتاجين تلاتة.')}</p>}
          {mode!=='RANKED' && <label>{t('Time in seconds','الوقت بالثواني')}<input name="seconds" type="number" defaultValue={20} min={5} max={120} required/></label>}
          {!['RANKED','DAILY'].includes(mode) && <label>{t('Approved public question IDs separated by commas','أرقام الأسئلة العامة المعتمدة وبينها فاصلة إنجليزي')}<input dir="ltr" name="questions" defaultValue="4,5,6" required pattern="[0-9]+(,[0-9]+)*"/></label>}
          <button type="submit" disabled={busy} className="control">{mode==='RANKED'?t('Find opponent','دوّر على منافس'):t('Play','العب')}</button>
        </form>
      </section>
      <section>
        <form onSubmit={e=>{
          e.preventDefault()
          const watch=(e.nativeEvent as SubmitEvent).submitter?.getAttribute('name')==='watch'
          run(async()=>{
            await request(api+'/'+encodeURIComponent(invite)+(watch?'/watch':'/join'),'POST')
            enter(invite)
          },'')
        }}>
          <label>{t('Room code','كود الأوضة')}<input required value={invite} pattern="[0-9a-fA-F\-]{36}" dir="ltr" onChange={e=>setInvite(e.target.value.trim())}/></label>
          <button type="submit" className="control" disabled={busy}>{t('Join room','ادخل الأوضة')}</button>
          <button type="submit" name="watch" className="control" disabled={busy}>{t('Watch scores as a spectator','اتفرّج على النقط كمشاهد')}</button>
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


