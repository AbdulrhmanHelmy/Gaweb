'use client'
import CurriculumSource from './CurriculumSource'
import QuestionMedia from '../QuestionMedia'
import { useState,useEffect,useRef } from 'react'
import { request } from '../api'
import { Workspace,useActivity } from '../workspace'

type Player={side?:number,player:number,ready:boolean,score:number,turn:number,finished:boolean}
type Room={invite?:string,review?:{title:string,correct:boolean,solutions:string[]}[],myScore?:number,hits?:number,missed?:number,lives?:number,spectator?:boolean,math?:string,image?:string,teams?:number[],mode:string,players:Player[],host:boolean,turn?:number,total:number,countdown:number,remaining:number,
  bracket?:number[][],champion?:number,waiting?:boolean,accuracy?:number,cleared?:number,
  title?:string,options?:string[],back?:number[],finished:boolean,correct?:boolean,bot?:number}
type Home={
  user:{displayName:string,level:number,xp:number,rating:number},
  platform?:{onlineUsers:number,activeMatches:number},
  games:{id:string,availability:string,nameEn:string,nameAr:string,descriptionEn:string,descriptionAr:string}[],
  resumableSessions:{code:string,mode:string}[],
  ownedTopics:{id:number,title:string,questionCount:number}[]
}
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
  const [sources,setSources]=useState<Home['ownedTopics']>([])
  const [scope,setScope]=useState('MINE')
  const [topic,setTopic]=useState('')
  const [home,setHome]=useState<Home>()
  useEffect(()=>{
    let active=true
    if(!home || code || scope==='CURRICULUM') return
    if(scope==='MINE'){
      setSources(home.ownedTopics)
      return
    }
    setSources([])
    request<Home['ownedTopics']>('/api/topics?scope='+scope).then(rows=>{
      if(active) setSources(rows)
    }).catch(()=>{if(active)setOffline(true)})
    return ()=>{active=false}
  },[scope,home?.ownedTopics,code])
  useEffect(()=>{
    if(!home)return
    let active=true
    const refresh=async()=>{
      if(document.hidden)return
      try{
        await request('/api/presence/heartbeat','POST',{})
        const platform=await request<Home['platform']>('/api/presence/summary')
        if(active)setHome(previous=>previous && {...previous,platform})
      }catch(error){
        if(active)setHome(previous=>previous && {...previous,platform:undefined})
        if(active && error instanceof Error && error.message==='401') location.replace('/account')
      }
    }
    const timer=setInterval(refresh,30000)
    document.addEventListener('visibilitychange',refresh)
    return ()=>{active=false;clearInterval(timer);document.removeEventListener('visibilitychange',refresh)}
  },[!!home])
  const [offline,setOffline]=useState(false)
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
    request<Home>('/api/dashboard').then(setHome).catch(error=>{
      if(error.message==='401') location.replace('/account')
    })
    const selected=new URLSearchParams(location.search).get('topic')
    if(selected && !code){
      sessionStorage.removeItem('activeRoom')
      setTopic(selected)
      document.getElementById("setup")?.scrollIntoView()
    }
    const link=new URLSearchParams(location.search).get('room')
    if(link){sessionStorage.removeItem('activeRoom');setInvite(link)}
    const saved=sessionStorage.getItem('activeRoom')
    if(!code && saved && !link) setCode(saved)
    else if(!code) run(async()=>setMatches(await request<Match[]>(api+'/history')),'')
    return ()=>{audio.current?.close();audio.current=null}
  },[code])
  function assess(turn:number,choices:number[]){
    run(async()=>update(await request<Room>(path,'POST',{turn,choices})),'')
  }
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
        <div className="matchHeading">
          <img src={'/covers/'+room.mode+'.svg'} width="110" alt=""/>
          <h2>{modes[room.mode]}</h2>
          {room.mode==='ROYALE' && <strong>{t('Still playing','لسه بيلعبوا')} {room.players.filter(p=>!p.finished).length}</strong>}
        </div>
        {room.lives!==undefined && <strong className="hearts" aria-live="polite">{t('Lives','محاولات')} {room.lives} {'♥'.repeat(room.lives)}</strong>}
        {room.accuracy!==undefined && <p>{t('Simulated accuracy','دقة الخصم الافتراضي')} {room.accuracy}%</p>}
        {room.cleared!==undefined && <section>
          <h3>{t('Levels cleared','المراحل اللي خلصتها')} {room.cleared} / {room.total}</h3>
          <progress className="w-full accent-amber-400" max={room.total} value={room.cleared}/>
        </section>}
        {room.bracket && <section>
          <h3>{t('Knockout bracket','أدوار خروج المغلوب')}</h3>
          <p>{t('A correct answer beats a miss. The server draws lots on equal results.','الإجابة الصح بتكسب. لو النتيجة متساوية السيرفر بيعمل قرعة.')}</p>
          {room.bracket.map((round,index)=><div className="actions my-3" key={index}>
            <strong>{round.length===1?t('Champion','البطل'):t('Round ','الدور ')+(index+1)}</strong>
            {round.filter((_,i)=>i%2===0).map((id,i)=><div key={id} className="rounded-xl bg-violet-900 p-3">
              {t('Player','لاعب')} {room.players.findIndex(p=>p.player===id)+1} {round[i*2+1]?' × '+t('Player','لاعب')+' '+(room.players.findIndex(p=>p.player===round[i*2+1])+1):round.length>1?t('Bye','تأهل مباشر'):''}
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
          <label>{t('Room code','كود الأوضة')}<input readOnly value={room.invite || code} dir="ltr"/></label>
          <div className="actions mt-4">
            {room.mode!=='RANKED' && <button className="control" onClick={()=>run(async()=>navigator.clipboard.writeText(share))}>{t('Copy invite link','انسخ لينك الدعوة')}</button>}
            <button className="control" disabled={busy} onClick={()=>action('ready')}>{t('Ready','جاهز')}</button>
            {room.host && <button className="control" disabled={busy || room.players.length<2 || !room.players.every(p=>p.ready)} onClick={()=>action('start')}>{t('Start match','ابدأ الماتش')}</button>}
          </div>
        </section>:room.finished?<section className="result">
          <h2>{t('Results','النتيجة')}</h2>
          <strong>{room.myScore} {points}</strong>
          <p>{t('Correct','صح')} {room.hits} · {t('Missed','غلط')} {room.missed}</p>
          {room.review?.map((entry,i)=><details key={i}>
            <summary dir="auto">{entry.correct?'✓':'×'} {entry.title}</summary>
            <p dir="auto">{entry.solutions.join(' · ')}</p>
          </details>)}
        </section>:room.countdown>0?<h2>{t('Starting in','هنبدأ كمان')} {room.countdown}</h2>:room.options && <section key={room.turn} className="round" data-mode={room.mode}>
          <div className="actions justify-between">
            <strong>{room.turn+1} / {room.total}</strong>
            {!room.back && <strong className="text-amber-300">{room.remaining} {t('seconds','ثانية')}</strong>}
          </div>
          <h2 dir="auto">{room.title}</h2>
          <QuestionMedia data={room} en={en}/>
          {room.back ? <div className="flip">
            <details><summary>{t('Flip card','اقلب الكارت')}</summary>{room.back.map(i=>room.options![i]).join(' · ')}</details>
            <div className="actions">
              <button className="control" disabled={busy} onClick={()=>assess(room.turn!,[])}>{t('Review again','راجع تاني')}</button>
              <button className="control" disabled={busy} onClick={()=>assess(room.turn!,room.back!)}>{t('I knew it','كنت عارفها')}</button>
            </div>
          </div> : <form onSubmit={e=>{
            e.preventDefault()
            const choices=new FormData(e.currentTarget).getAll('option').map(Number)
            assess(room.turn!,choices)
          }}>
            {room.options.map((option,i)=><label key={i} className="control" dir="auto"><input name="option" type="checkbox" value={i}/>{option}</label>)}
            <button type="submit" className="control" disabled={busy}>{t('Lock answer','ثبّت إجابتك')}</button>
          </form>}
        </section>}
        <section>
          {room.teams && <h3>{t('Gold','دهبي')} {room.teams[0]} · {t('Blue','أزرق')} {room.teams[1]}</h3>}
          {room.players.map((player,i)=><div key={player.player} className="actions justify-between py-3">
            <strong>{t('Player','لاعب')} {i+1} {room.mode==='TEAM' && player.side!=null && (player.side===1?t('Blue','أزرق'):t('Gold','دهبي'))}</strong>
            {room.turn===undefined?(player.ready?t('Ready','جاهز'):t('Waiting','مستني')):player.score+' '+points}
          </div>)}
          {room.bot!==undefined && <div>{modes.BOT} · {room.bot} {points}</div>}
        </section>
      </>}
    </> : <>
      {home && <div className="discovery">
        <div className="playerbar">
          <strong>{home.user.displayName}</strong>
          <span>{t('Level','المستوى')} {home.user.level} · {home.user.xp} {t('XP','خبرة')}</span>
          <span>{t('Rating','التقييم')} {home.user.rating}</span>
          <span className="online">{home.platform ? <>● {home.platform.onlineUsers} {t('online','متصل')} · {home.platform.activeMatches} {t('live matches','مباراة شغالة')}</> : t('Activity unavailable','النشاط مش متاح دلوقتي')}</span>
        </div>
        {home.resumableSessions?.length>0 && <div className="actions">
          <strong>{t('Continue playing','كمّل لعب')}</strong>
          {home.resumableSessions.map(item=><button key={item.code} className="control" onClick={()=>enter(item.code)}>{modes[item.mode]}</button>)}
        </div>}
        <div className="actions">
          <a className="control" href="/studio">{t('Build a new topic','اعمل موضوع جديد')}</a>
          <a className="control" href="/rewards">{t('Leaderboard','الترتيب')}</a>
        </div>
        <div className="shelf">
          {home.games.map(game=><button key={game.id} disabled={game.availability==='LOCKED'} aria-pressed={mode===game.id} onClick={()=>{
            setMode(game.id)
            document.getElementById('setup')?.scrollIntoView({block:'start'})
          }}>
            <img src={'/covers/'+game.id+'.svg'} alt=""/>
            <strong>{en?game.nameEn:game.nameAr}</strong>
            <span>{game.availability==='LOCKED'?t('Multiplayer restricted','اللعب الجماعي مقفول'):en?game.descriptionEn:game.descriptionAr}</span>
          </button>)}
        </div>
      </div>}
      <section id="setup">
        <form onSubmit={e=>{
          e.preventDefault()
          const data=new FormData(e.currentTarget)
          const sourceId=Number(data.get('sourceId')) || undefined
          const seconds=Number(data.get('seconds')??20)
          run(async()=>enter(await request<string>(api,'POST',{mode,questions:[],sourceId,seconds,difficulty:data.get('difficulty')})),'')
        }}>
          <label>{t('Game mode','طريقة اللعب')}<select value={mode} onChange={e=>setMode(e.target.value)}>
            {Object.entries(modes).map(([id,label])=><option key={id} disabled={home?.games.some(game=>game.id===id && game.availability==='LOCKED')} value={id}>{label}</option>)}
          </select></label>
          {mode==='BOT' && <label>{t('Opponent difficulty','صعوبة الخصم')}<select name="difficulty" defaultValue="MEDIUM">
            <option value="EASY">{t('Easy','سهل')} · 35%</option>
            <option value="MEDIUM">{t('Medium','متوسط')} · 65%</option>
            <option value="HARD">{t('Hard','صعب')} · 90%</option>
          </select></label>}
          {mode==='ADVENTURE' && <p>{t('Clear each level to save your progress. Use the same question sequence to resume.','كل مرحلة بتعدّيها بتتحفظ. اختار نفس الأسئلة بنفس الترتيب عشان تكمّل.')}</p>}
          {mode==='TOURNAMENT' && <p>{t('Add one question per knockout round. Four players need two questions, eight need three.','ضيف سؤال لكل دور. أربع لاعيبة محتاجين سؤالين، وتمانية محتاجين تلاتة.')}</p>}
          {!['RANKED','DAILY','CARDS'].includes(mode) && <label>{t('Time in seconds','الوقت بالثواني')}<input name="seconds" type="number" defaultValue={20} min={5} max={120} required/></label>}
          {!['RANKED','DAILY'].includes(mode) && <fieldset className="grid gap-3"><legend>{t('Question collection','مجموعة الأسئلة')}</legend>
            {!['TEAM','FRIENDLY','ASYNC','ROOM','ROYALE','TOURNAMENT'].includes(mode) && <select
              aria-label={t('Collection type','نوع المجموعة')} value={scope} onChange={event=>{
                setTopic('')
                setScope(event.target.value)
              }}>
              <option value="MINE">{t('My library','مكتبتي')}</option>
              <option value="SHARED">{t('Shared with me','متشارك معايا')}</option>
              <option value="PUBLIC">{t('Public topics','مواضيع عامة')}</option>
              <option value="CURRICULUM">{t('Curriculum topics','مواضيع المنهج')}</option>
            </select>}
            {scope==='CURRICULUM' && !['TEAM','FRIENDLY','ASYNC','ROOM','ROYALE','TOURNAMENT'].includes(mode)
              ? <CurriculumSource en={en}/>
              : <select name="sourceId" aria-label={t('Topic','موضوع')} key={mode+topic+scope+sources.length} defaultValue={topic || ''}>
              <option value="">{t('Reviewed public questions','أسئلة عامة مراجَعة')}</option>
              {!['TEAM','FRIENDLY','ASYNC','ROOM','ROYALE','TOURNAMENT'].includes(mode) &&
                sources.filter(topic=>topic.questionCount>0).map(topic=>
                  <option key={topic.id} value={topic.id}>{topic.title} · {topic.questionCount}</option>)}
            </select>}
          </fieldset>}
          <button type="submit" disabled={busy || home?.games.some(game=>game.id===mode && game.availability==='LOCKED')} className="control">{mode==='RANKED'?t('Find opponent','دوّر على منافس'):t('Play','العب')}</button>
        </form>
      </section>
      <section>
        <form onSubmit={e=>{
          e.preventDefault()
          const watch=(e.nativeEvent as SubmitEvent).submitter?.getAttribute('name')==='watch'
          run(async()=>{
            const action=watch?'/watch':'/join'
            if(invite.length===12) {
              enter(await request<string>(api+'/invite/'+invite+action,'POST'))
            } else {
              await request(api+'/'+encodeURIComponent(invite)+action,'POST')
              enter(invite)
            }
          },'')
        }}>
          <label>{t('Room code','كود الأوضة')}<input required value={invite} pattern="([0-9a-fA-F]{12}|[0-9a-fA-F\\-]{36})" dir="ltr" onChange={e=>setInvite(e.target.value.trim())}/></label>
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


