import {useEffect,useState} from 'react'
import {request} from '../api'
import type {Home} from './Arena'
import './setup.css'

type Row={id:number,title?:string,nameEn?:string,nameAr?:string,hasChildren?:boolean,type?:string}
type State={
 step:number,query?:string,scope?:string,path:Row[],page:number,sourceId?:number,label?:string,
 untimed?:boolean,count?:number,seconds:number,questionDifficulty?:string,language?:string,difficulty?:string,playerLimit?:number
}

function initial():State{
 const topic=Number(new URLSearchParams(location.search).get('topic'))
 return history.state?.setup ?? {step:0,path:[],page:0,seconds:20,sourceId:topic||undefined}
}

export default function Setup({game,en,title,enter,exit}:{
 game:Home['games'][number],en:boolean,title:string,enter:(code:string)=>void,exit:()=>void
}){
 const t=(a:string,b:string)=>en?a:b
 const mode=game.id
 const ranked=mode==='RANKED', automatic=ranked || mode==='DAILY'
 const group=['TEAM','TOURNAMENT','ROOM','ASYNC','ROYALE'].includes(mode)
 const multi=group || mode==='FRIENDLY' || ranked
 const total=mode==='EXAM'||mode==='SPEED'||mode==='ADVENTURE'
 const [state,set]=useState<State>(initial)
 const {step,scope,path,page,sourceId,questionDifficulty,language,seconds}=state
 const [busy,setBusy]=useState(false)
 const [error,setError]=useState('')
 const [available,setAvailable]=useState<number>()
 const [rows,setRows]=useState<Row[]>()
 const query=state.query??''
 const parent=path.at(-1)
 const curriculum=scope==='CURRICULUM'
 const label=(row:Row)=>row.title || (en?row.nameEn:row.nameAr) || row.nameAr || row.nameEn
 const filters={mode,sourceId,questionDifficulty,language}
 const [counts,setCounts]=useState<Record<number,number>>({})
 useEffect(()=>{
   let live=true
   setCounts({})
   if(step!==1 || !rows?.length || !scope || mode==='FRIENDLY' && scope==='MINE')return
   const params=new URLSearchParams({mode,roots:rows.map(row=>row.id).join(',')})
   request<Record<number,number>>('/api/games/counts?'+params).then(data=>{
     if(live)setCounts(data)
   }).catch(()=>{if(live)setError(t('Counts unavailable','الأعداد مش متاحة'))})
   return ()=>{live=false}
 },[rows,mode,scope,step])
 function change(patch:Partial<State>,push=false){
   const next={...state,...patch}
   if('questionDifficulty' in patch || 'language' in patch || 'sourceId' in patch)setAvailable(undefined)
   if(push){
     history.pushState({setup:next},'','/play?game='+mode)
     window.scrollTo(0,0)
   }else history.replaceState({setup:next},'',location.href)
   setError('')
   set(next)
 }
 useEffect(()=>{
   history.replaceState({setup:state},'',location.href)
   function read(){set(initial());setError('')}
   window.addEventListener('popstate',read)
   return ()=>window.removeEventListener('popstate',read)
 },[])
 useEffect(()=>{
   let live=true
   setAvailable(undefined)
   if(!step || step===1 && !automatic && !sourceId && scope!=='GENERAL')return
   const params=new URLSearchParams({mode})
   if(sourceId)params.set('sourceId',String(sourceId))
   if(questionDifficulty)params.set('questionDifficulty',questionDifficulty)
   if(language)params.set('language',language)
   request<{available:number}>('/api/games/pool?'+params).then(data=>{
     if(live)setAvailable(data.available)
   }).catch(()=>{if(live)setError(t('Unable to check access.','مش قادرين نتأكد من الصلاحية.'))})
   return ()=>{live=false}
 },[step,mode,scope,sourceId,language,questionDifficulty])
 useEffect(()=>{
   let live=true
   setRows(undefined)
   if(step!==1 || !scope || scope==='GENERAL')return
   const url=curriculum?'/api/curriculum/'+(parent?'children?parentId='+parent.id+'&':'grades?'):
      '/api/topics?scope='+scope+'&q='+encodeURIComponent(query)+'&'
   request<Row[]>(url+'page='+page).then(data=>{if(live)setRows(data)})
     .catch(()=>{if(live)setError(t('Cannot load topics','مش قادرين نحمّل المواضيع'))})
   return ()=>{live=false}
 },[scope,parent,page,step,query])
 const sources=[
   ['CURRICULUM','🎓',t('Egyptian curriculum','المنهج المصري')],
   ['GENERAL','🌍',t('General knowledge','معلومات عامة')],
   ['MINE','📚',t('My topics','مواضيعي')],
   ['SHARED','🤝',t('Shared topics','مواضيع متشاركة معايا')],
   ['PUBLIC','🏅',t('Reviewed community topics','مواضيع المجتمع المراجعة')]
 ].filter(([id])=>!multi || !['MINE','SHARED'].includes(id))
 const rules:Record<string,string>={
   CLASSIC:t('Pick the correct answers before each deadline.','اختار الإجابات الصح قبل نهاية وقت كل سؤال.'),
   SURVIVAL:t('Three lives. Each miss costs one.','معاك ٣ محاولات. كل غلطة بتاخد واحدة.'),
   SPEED:t('One clock for the whole deck. Answer as many as you can.','وقت واحد لكل الأسئلة. جاوب على قد ما تقدر.'),
   RANKED:t('Ten approved competition questions. Your result affects your rating.','١٠ أسئلة معتمدة للمنافسة. النتيجة بتأثر على تصنيفك.'),
   BOT:t('Beat a simulated opponent with adjustable accuracy.','حاول تكسب الكمبيوتر واختار دقته.'),
   FRIENDLY:t('Invite a friend and get ready together.','اعزم صاحبك واضغطوا جاهز.'),
   TEAM:t('Two teams assigned automatically. Add your points together.','فريقين بالتوزيع التلقائي. اجمعوا نقطكم سوا.'),
   ROOM:t('Share the room code. Start when everyone is ready.','شارك كود الأوضة وابدأ لما الكل يجهز.'),
   ASYNC:t('Send an invite. Each player starts their own clock within seven days.','ابعت دعوة. كل لاعب يبدأ في وقته خلال أسبوع.'),
   TOURNAMENT:t('Each stage needs three questions and one tie-breaker. A persistent tie eliminates both players or draws the final.','كل دور محتاج ٣ أسئلة وسؤال فاصل. لو التعادل استمر الاتنين بيخرجوا أو النهائي بينتهي بالتعادل.'),
   EXAM:t('Finish the exam to see your answers and solutions.','خلّص الامتحان عشان تراجع إجاباتك والحلول.'),
   ADVENTURE:t('A miss ends the run. Resume the same route from your checkpoint.','الغلطة بتنهي الجولة. كمّل نفس المسار من آخر مرحلة.'),
   CARDS:t('Flip each card and mark what you knew. No timer.','اقلب الكارت وقيّم نفسك من غير مؤقت.'),
   DAILY:t('One shared selection each day, up to ten questions.','مجموعة ثابتة كل يوم لحد ١٠ أسئلة.'),
   ROYALE:t('A wrong answer eliminates you. Stay in until the end.','الغلط بيخرجك من المنافسة. كمّل للآخر.')
 }
 const count=ranked?10:mode==='DAILY'?Math.min(10,available??0):state.count??Math.min(10,available??0)
 const limit=state.playerLimit??(mode==='TOURNAMENT'?2:8)
 const insufficient=available===undefined || !available || available<count
 const levels=['EASY','MEDIUM','HARD']
 const names=[t('Easy','سهل'),t('Medium','متوسط'),t('Hard','صعب')]
 const steps=[t('Details','التفاصيل'),t('Content','المحتوى'),t('Settings','الإعدادات')]
 const clock=mode==='CARDS'?t('Untimed','من غير وقت'):total?t('Total seconds','ثواني للجولة كلها'):t('Seconds per question','ثواني لكل سؤال')
 async function start(){
   setBusy(true)
   const config=automatic?{mode,sourceId:ranked?sourceId:undefined,seconds:ranked?20:30}:{...filters,count,seconds,
     difficulty:mode==='BOT'?state.difficulty??'MEDIUM':undefined,playerLimit:group?limit:undefined}
   try{enter(await request<string>('/api/games'+(mode==='EXAM' && state.untimed?'?untimed=true':''),'POST',{...config,questions:[]}))}
   catch(e){
     setBusy(false)
     setError(e instanceof Error && e.message==='422'?t('Too few matching questions. Reduce the count or change filters.','الأسئلة المطابقة مش كفاية. قلّل العدد أو غيّر الفلاتر.'):t('Unable to start. Check access and settings.','مش قادرين نبدأ. راجع الصلاحيات والإعدادات.'))
   }
 }
 const fixed=ranked?t('Approved competition deck','أسئلة التصنيف المعتمدة'):t('Today’s reviewed deck','أسئلة النهارده المراجعة')
 const amount=<p aria-live="polite">{available===undefined?'…':available+' '+t('playable questions','سؤال متاح')}</p>
 return <main id="setup" dir={en?'ltr':'rtl'}>
   <header><button onClick={()=>step?history.back():exit()}>{en?'←':'→'} {t('Back','رجوع')}</button>
     <a href="/play"><img src="/icon.svg" alt="" width="30"/>{t('Gaweb','جاوب')}</a></header>
   <nav>{steps.map((name,i)=><b key={name} aria-current={i===step?'step':undefined}>{i+1} · {name}</b>)}</nav>
   <div className="stage" key={step}>
    <div className="art"><img src={mode==='ROYALE'?'/royale.webp':'/covers/'+mode+'.svg'} alt=""/>
      <div><strong>✦ {group?'2–32':multi?'2':'1'} {t('players','لاعب')}</strong>
      <h1>{title}</h1><p>{rules[mode]}</p></div>
    </div>
    {!step && <>
      <p>◷ {clock} {automatic?(ranked?20:30):mode==='CARDS'?'':t(' · 5–120',' · ٥–١٢٠')}</p>
      <button className="go" disabled={game.availability==='LOCKED'} onClick={()=>change(state.sourceId && !multi && !automatic?{step:1,scope:'MINE',label:t('Selected topic','الموضوع المختار')}:{step:1},true)}>▶ {t('Play','العب')}</button>
    </>}
    {step===1 && <>
      <h2>{steps[1]}</h2>
      {mode==='DAILY'?<strong>{fixed}</strong>:!scope?<div className="choices">

        {mode==='FRIENDLY' && <button onClick={()=>change({scope:'MINE',sourceId:undefined,page:0,path:[]},true)}>{t('Private bank · adults only, share questions with one guest','بنك خاص · للكبار بس، شارك الأسئلة مع ضيف واحد')}</button>}
        {sources.filter(([id])=>!ranked || ['GENERAL','CURRICULUM'].includes(id)).map(([id,icon,name])=><button key={id} data-source={id} onClick={()=>{
          change({query:'',scope:id,sourceId:undefined,label:name,page:0,path:[],count:undefined},true)
        }}><span>{icon}</span>{name}</button>)}
      </div>:<>
        <h3>{sources.find(row=>row[0]===scope)?.[2]}</h3>
        {scope!=='GENERAL' && <>
          {!curriculum && <input type="search" placeholder={t('Search topics','دوّر على موضوع')} aria-label={t("Search topics","دوّر على موضوع")} value={query} onChange={e=>{
            change({query:e.target.value,page:0,sourceId:undefined,label:undefined})
          }}/>}
          <div className="choices">{rows?.map(row=><button key={row.id} aria-pressed={sourceId===row.id} onClick={()=>
            change({sourceId:row.id,label:label(row),page:0,path:curriculum?[...path,row]:path},curriculum)
          }><bdi>{label(row)}</bdi> {counts[row.id]!==undefined && <small>{counts[row.id]} {t('questions','سؤال')}</small>} {row.hasChildren?' ›':''}</button>)}</div>
          {!rows?.length && !parent && <p>{rows?t('No topics found','مفيش مواضيع'):'…'}</p>}
          {page>0 && <button onClick={()=>change({page:page-1})}>{t('Previous','السابق')}</button>}
          {rows?.length===(curriculum?50:20) && <button onClick={()=>change({page:page+1})}>{t('More','المزيد')}</button>}
        </>}
      </>}
      {(mode==='DAILY' || sourceId || scope==='GENERAL') && <>
        <p>{path.map(label).join(' / ') || state.label}</p>{amount}
        <button className="go" disabled={available===undefined || ranked && available<10 || !automatic && !available || curriculum && (parent?.type? !['SUBJECT','UNIT','LESSON','TOPIC'].includes(parent.type):path.length<3)} onClick={()=>change({step:2,count:automatic?undefined:state.count??Math.min(10,available??0)},true)}>{t('Configure match','ظبط الماتش')}</button>
      </>}
    </>}
    {step===2 && <>
      <h2>{steps[2]}</h2>
      <strong>{automatic?fixed:state.label}</strong>{amount}
      {automatic?<p>{count} × {ranked?20:30} {t('seconds','ثانية')}</p>:<>
        <label>{t('Questions','عدد الأسئلة')}
          <input type="number" min={1} max={30} value={state.count??(count||'')} onChange={e=>change({count:Number(e.target.value)})}/></label>
        {mode==='EXAM' && <label><input type="checkbox" checked={!!state.untimed} onChange={e=>change({untimed:e.target.checked})}/>{t('Untimed','من غير وقت')}</label>}
        {mode!=='CARDS' && !(mode==='EXAM' && state.untimed) && <label>{clock}<input type="number" min={5} max={120} value={seconds} onChange={e=>change({seconds:Number(e.target.value)})}/></label>}
        {group && <label>{t('Player limit','أقصى عدد لاعبين')}<input type="number" min={2} max={32} value={limit} onChange={e=>change({playerLimit:Number(e.target.value)})}/></label>}
        {mode==='BOT' && <label>{t('Bot difficulty','صعوبة الكمبيوتر')}<select value={state.difficulty??'MEDIUM'} onChange={e=>change({difficulty:e.target.value})}>{levels.map((v,i)=><option key={v} value={v}>{names[i]} · {[35,65,90][i]}%</option>)}</select></label>}
        <details><summary>{t('Filter questions','فلتر الأسئلة')}</summary>
          <label>{t('Question difficulty','صعوبة الأسئلة')}<select value={questionDifficulty??''} onChange={e=>change({questionDifficulty:e.target.value||undefined})}>
            <option value="">{t('Any','الكل')}</option>{levels.map((v,i)=><option key={v} value={v}>{names[i]}</option>)}</select></label>
          <label>{t('Question language','لغة الأسئلة')}<select value={language??''} onChange={e=>change({language:e.target.value||undefined})}>
            <option value="">{t('All languages','كل اللغات')}</option><option value="ar">{t('Arabic','عربي')}</option><option value="en">{t('English','إنجليزي')}</option></select></label>
        </details>
      </>}
      {insufficient && available!==undefined && <p role="alert">{automatic?t('Waiting for enough approved questions.','مستنيين عدد كفاية من الأسئلة المعتمدة.'):t('Choose fewer questions or change filters.','قلّل عدد الأسئلة أو غيّر الفلاتر.')}</p>}
      {mode==='TOURNAMENT' && count<4*Math.ceil(Math.log2(limit)) && <p>{4*Math.ceil(Math.log2(limit))+' '+t('questions required','سؤال مطلوب')}</p>}
      <button className="go" type="submit" disabled={busy || insufficient || !Number.isInteger(count) || !Number.isInteger(seconds) || !Number.isInteger(limit) || count<1 || count>30 || seconds<5 || seconds>120 || group && (limit<2 || limit>32) || mode==='TOURNAMENT' && count<4*Math.ceil(Math.log2(limit))} onClick={start}>
        {busy?'…':ranked?t('Find opponent','دور على منافس'):t('Start game','ابدأ اللعبة')}
      </button>
    </>}
    {error && <p role="alert">{error}</p>}
   </div>
 </main>
}
