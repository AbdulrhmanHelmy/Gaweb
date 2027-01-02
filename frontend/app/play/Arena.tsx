'use client'
import Setup from './Setup'
import QuestionMedia from '../QuestionMedia'
import { useState,useEffect,useRef } from 'react'
import { request } from '../api'
import { Workspace,useActivity } from '../workspace'

type Player={placement?:number,knockout_outcome?:string,royale_outcome?:string,host?:boolean,side?:number,player:number,ready:boolean,score:number,turn:number,finished:boolean}
type Room={selectStage?:boolean,checkpoint?:number,questions?:{title:string,options:string[],choices:number[],marked:boolean,math?:string,image?:string,solutions?:string[],correct?:boolean,explanation?:string}[],answered?:number,unanswered?:number,duration?:number,incorrect?:number,pairedCode?:string,ready?:boolean,invite?:string,review?:{title:string,correct:boolean,solutions:string[]}[],myScore?:number,hits?:number,missed?:number,lives?:number,spectator?:boolean,math?:string,image?:string,teams?:number[],mode:string,players:Player[],host:boolean,turn?:number,total:number,countdown:number,remaining:number,
  bracket?:number[][],outcome?:"WON"|"DRAWN"|"ELIMINATED",draw?:boolean,champion?:number,waiting?:boolean,accuracy?:number,cleared?:number,
  title?:string,options?:string[],back?:number[],finished:boolean,correct?:boolean,bot?:number}
import Lobby from './Lobby'
export type Home={
  user:{displayName:string,level:number|null,league?:string,globalRank?:number,xp:number,rating:number},
  platform?:{onlineUsers:number,activeMatches:number},
  games:{id:string,availability:string,nameEn:string,nameAr:string,descriptionEn:string,descriptionAr:string}[],
  resumableSessions:{code:string,mode:string}[],
  ownedTopics:{id:number,title:string,questionCount:number}[]
}
export type Match={code:string,mode:string,score:number,finished:boolean}

export default function Arena({en}:{en:boolean}){
  const t=(english:string,arabic:string)=>en?english:arabic
  const modes:Record<string,string>={
    CLASSIC:t('Classic quiz','اختبار عادي'),RANKED:t('Ranked duel','تحدي تصنيف'),FRIENDLY:t('Friendly duel','تحدي ودّي'),
    BOT:t('Simulated opponent','خصم افتراضي'),SPEED:t('Speed run','سباق الوقت'),SURVIVAL:t('Survival','البقاء'),
    TEAM:t('Team battle','معركة الفرق'),ROYALE:t('Battle royale','آخر واحد واقف'),ROOM:t('Private room','أوضة خاصة'),
    DAILY:t('Daily challenge','تحدي النهارده'),TOURNAMENT:t('Tournament','بطولة'),ADVENTURE:t('Adventure','مغامرة'),
    CARDS:t('Flashcards','كروت مراجعة'),EXAM:t('Exam','امتحان'),ASYNC:t('Async challenge','تحدي في وقتك')
  }
  const [index,setIndex]=useState(0)
  const [code,setCode]=useState('')
  const [home,setHome]=useState<Home>()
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
  const [screen,setScreen]=useState('')
  useEffect(()=>{
    function read(){
      const game=new URLSearchParams(location.search).get('game')
      setScreen(game && Object.hasOwn(modes,game)?game:'')
    }
    read()
    window.addEventListener('popstate',read)
    return ()=>window.removeEventListener('popstate',read)
  },[])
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
      history.replaceState(null,'','/play?game=CLASSIC&topic='+encodeURIComponent(selected))
      setScreen('CLASSIC')
    }
    const link=new URLSearchParams(location.search).get('room')
    if(link){sessionStorage.removeItem('activeRoom');setInvite(link);setScreen('join')}
    const saved=sessionStorage.getItem('activeRoom')
    if(!code && saved && !link && !location.search.includes('game=')) setCode(saved)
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
        if(live && state.pairedCode){enter(state.pairedCode);return}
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
    setIndex(0)
    setRoom(undefined)
    setFeedback('')
    setOffline(false)
    if(id) sessionStorage.setItem('activeRoom',id)
    else sessionStorage.removeItem('activeRoom')
    history.replaceState(null,'','/play')
    setScreen('')
    setCode(id)
  }
  function action(name:string){
    run(async()=>{
      await request(path+'/'+name,'POST')
      if(name==='cancel'||name==='leave') enter('')
    },'')
  }
  const share=code?location.origin+'/play?room='+(room?.invite||code):''
  const points=t('points','نقطة')
  if(!code && !screen){
    if(!home)return <output>{status || t('Loading games…','بنحمّل الألعاب…')}</output>
    return <Lobby {...{home,en,matches,enter,modes}} open={id=>{
      if(id!=='join')history.pushState(null,'','/play?game='+id)
      setScreen(id)
      window.scrollTo(0,0)
    }}/>
  }
  if(!code && screen!=='join'){
    const game=home?.games.find(item=>item.id===screen)
    if(!game)return <output>{t('Loading game…','بنحمّل اللعبة…')}</output>
    return <Setup key={screen} {...{game,en,enter}} title={modes[screen]} exit={()=>{
      history.pushState(null,'','/play')
      setScreen('')
    }}/>
  }
  if(room?.selectStage && room.total && room.checkpoint!==undefined) {
    const checkpoint=room.checkpoint
    const start=(index:number)=>run(async()=>{
      await request(path+'/stage','POST',{index})
      update(await request<Room>(path))
    },'')
    return <Workspace en={en} title={modes.ADVENTURE}>
      <section>
        <h2>{t('Checkpoint','آخر مرحلة خلصتها')} {checkpoint} / {room.total}</h2>
        {Array.from({length:room.total},(_,i)=><button className="control" key={i}
          disabled={busy || i>checkpoint} onClick={()=>start(i)}>
          {i+1} · {i<checkpoint?t('Completed · Replay','خلصت · العب تاني'):i===checkpoint?t('Available · Continue','متاحة · كمّل'):t('Locked','مقفولة')}
        </button>)}
        <button className="control" onClick={()=>enter('')}>{t('Back to games','ارجع للألعاب')}</button>
        <output>{status}</output>
      </section>
    </Workspace>
  }
  if(room?.questions){
    const items=room.questions
    const q=items[index]
    const save=(choices:number[],marked=q.marked)=>run(async()=>{
      update(await request<Room>(path,'POST',{turn:index,choices,marked}))
    },'')
    return <Workspace en={en} title={modes.EXAM}>
      <section key={code}>
        <button className="control" onClick={()=>enter('')}>{t('Back to games','ارجع للألعاب')}</button>
        <p>{t('Answered','جاوبت')} {room.answered} / {items.length} · {t('Unanswered','من غير إجابة')} {room.unanswered}
          {room.remaining!==undefined && !room.finished && <> · {room.remaining} {t('seconds left','ثانية باقية')}</>}</p>
        {room.finished && <p>{t('Score','النتيجة')} {room.myScore} · {t('Correct','صح')} {room.hits} · {t('Incorrect','غلط')} {room.incorrect} · {t('Accuracy','الدقة')} {room.accuracy?.toFixed(1)}% · {room.duration} {t('seconds','ثانية')}</p>}
        <nav>{items.map((item,i)=><button className="control" key={i} aria-current={index===i?'step':undefined} onClick={()=>setIndex(i)}>
          {i+1} {item.choices.length?'✓':'○'} {item.marked?'⚑':''}
        </button>)}</nav>
        <h2>{index+1}. {q.title}</h2>
        <QuestionMedia data={q} en={en}/>
        {q.options.map((option,i)=><label className="control" key={i}>
          <input type="checkbox" checked={q.choices.includes(i)} disabled={busy||room.finished}
            onChange={e=>save(e.target.checked?[...q.choices,i]:q.choices.filter(n=>n!==i))}/>{option}
        </label>)}
        {room.finished?<div>
          <strong>{!q.choices.length?t('Unanswered','من غير إجابة'):q.correct?t('Correct','صح'):t('Incorrect','غلط')}</strong>
          <p>{t('Solution','الحل')} · {q.solutions?.join(' · ')}</p><p>{q.explanation}</p>
        </div>:<>
          <button className="control" disabled={busy} onClick={()=>save([])}>{t('Clear answer','امسح الإجابة')}</button>
          <button className="control" disabled={busy} onClick={()=>save(q.choices,!q.marked)}>{q.marked?t('Remove flag','شيل العلامة'):t('Mark for review','علّم للمراجعة')}</button>
        </>}
        <button className="control" disabled={!index} onClick={()=>setIndex(index-1)}>{t('Previous','السابق')}</button>
        <button className="control" disabled={index+1===items.length} onClick={()=>setIndex(index+1)}>{t('Next','التالي')}</button>
        {!room.finished && <details><summary>{t('Review before submission','راجع قبل التسليم')}</summary>
          {items.map((item,i)=><button className="control" key={i} onClick={()=>setIndex(i)}>{i+1} {item.marked?'⚑':''} {item.choices.map(n=>item.options[n]).join(' · ')||t('Unanswered','من غير إجابة')}</button>)}
          <button className="control" disabled={busy} onClick={()=>run(async()=>update(await request<Room>(path+'/submit','POST')),'')}>{t('Submit exam','سلّم الامتحان')}</button>
        </details>}
        <output>{status}</output>
      </section>
    </Workspace>
  }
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
          <p>{t('Three questions per pair, then one tie-breaker. If still tied, both leave the bracket. A tied final is a draw.','٣ أسئلة لكل مواجهة وبعدها سؤال فاصل. لو التعادل استمر الاتنين بيخرجوا، ولو في النهائي النتيجة تعادل.')}</p>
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
          {room.mode==='RANKED'?<p>{t('Searching for an opponent…','بندور على منافس…')}</p>:<>
          <label>{t('Room code','كود الأوضة')}<input readOnly value={room.invite || code} dir="ltr"/></label></>}
          <div className="actions mt-4">
            {room.mode!=='RANKED' && <button className="control" onClick={()=>run(async()=>navigator.clipboard.writeText(share))}>{t('Copy invite link','انسخ لينك الدعوة')}</button>}
            <button className="control" disabled={busy} hidden={room.mode==='RANKED'} onClick={()=>action(room.ready?'unready':'ready')}>{room.ready?t('Not ready','مش جاهز'):t('Ready','جاهز')}</button>
            <button className="control" disabled={busy} onClick={()=>action('leave')}>{room.host?t('Cancel','إلغاء'):t('Leave','اخرج')}</button>
            {room.host && room.mode!=='RANKED' && <button className="control" disabled={busy || room.players.length<2 || !room.players.every(p=>p.ready)} onClick={()=>action('start')}>{t('Start match','ابدأ الماتش')}</button>}
          </div>
        </section>:room.finished?<section className="result">
          {room.outcome==="WON" && <strong>{t("Winner","كسبت")}</strong>}
          {room.outcome==="ELIMINATED" && <strong>{t("Eliminated","خرجت من الجولة")}</strong>}
          {(room.draw || room.outcome==="DRAWN") && <strong>{t("Draw","تعادل")}</strong>}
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
            <strong>{t('Player','لاعب')} {i+1} {player.host && t('(host)','(صاحب الأوضة)')} {room.mode==='TEAM' && player.side!=null && (player.side===1?t('Blue','أزرق'):t('Gold','دهبي'))}</strong>
            {player.placement && <span>{t('Place','المركز')} {player.placement}</span>}
            {(player.knockout_outcome??player.royale_outcome)==='WON' && <span>{t('Winner','الفائز')}</span>}
            {(player.knockout_outcome??player.royale_outcome)==='DRAWN' && <span>{t('Draw','تعادل')}</span>}
            {(player.knockout_outcome??player.royale_outcome)==='ELIMINATED' && <span>{t('Eliminated','خرج من المنافسة')}</span>}
            {room.turn===undefined?(player.ready?t('Ready','جاهز'):t('Waiting','مستني')):player.score+' '+points}
          </div>)}
          {room.bot!==undefined && <div>{modes.BOT} · {room.bot} {points}</div>}
        </section>
      </>}
    </> : <>
      <button className="control" onClick={()=>{history.replaceState(null,'','/play');setScreen('')}}>{t('Back to games','ارجع للألعاب')}</button>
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
    </>}
  </Workspace>
}
