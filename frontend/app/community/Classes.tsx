'use client'
import QuestionMedia from '../QuestionMedia'
import { useState,useEffect,useRef } from 'react'
import { request } from '../api'
import { useActivity } from '../workspace'

type Child={id:number,name:string,multiplayerAllowed:boolean,groupsAllowed:boolean}
type Circle={id:number,title:string,classroom:boolean,invite?:string}
type Summary={name:string,attempts:number,correct:number,subject:string,topic:string}
type Detail={deadline?:string,members:{id:number,name:string,attempted:number,correct:number}[],tasks:{id:number,title:string}[]}
type Question={title:string,data:{image?:string,math?:string,options:string[],type:string}}
type Feedback={correct:boolean,explanation:string,answers:number[]}
const api='/api/circles'

export default function Classes({en}:{en:boolean}){
  const t=(english:string,arabic:string)=>en?english:arabic
  const {run,busy,status}=useActivity(en)
  const panel=useRef<HTMLDetailsElement>(null)
  useEffect(()=>{
    if(location.hash==='#family' && panel.current){
      panel.current.open=true
      document.getElementById('family')?.scrollIntoView()
      run(async()=>setChildren(await request<Child[]>(api+'/children')),'')
    }
  },[])
  const [children,setChildren]=useState<Child[]>()
  const [family,setFamily]=useState<Summary[]>()
  const [circles,setCircles]=useState<Circle[]>()
  const [active,setActive]=useState<Circle>()
  const [detail,setDetail]=useState<Detail>()
  const [question,setQuestion]=useState<Question & {id:number}>()
  const [feedback,setFeedback]=useState<Feedback>()
  const empty=t('Nothing here yet','لسه مفيش حاجة هنا')
  async function load(){
    setActive(undefined)
    setDetail(undefined)
    setQuestion(undefined)
    setCircles(await request<Circle[]>(api))
    setFamily(await request<Summary[]>(api+'/family'))
  }
  async function open(circle:Circle){
    const data=await request<Detail>(api+'/'+circle.id)
    setDetail(data)
    setActive(circle)
    setQuestion(undefined)
  }
  return <>
    <output aria-live="polite">{status}</output>
    <details ref={panel}>
      <summary>{t('Classes, groups and family','الفصول والمجموعات والعيلة')}</summary>
      <div className="grid md:grid-cols-2 gap-6">
        <form onSubmit={e=>{
          e.preventDefault()
          const data=new FormData(e.currentTarget)
          run(async()=>{await request(api,'POST',{title:data.get('title'),classroom:data.has('classroom')});await load()})
        }}>
          <label>{t('Group name','اسم المجموعة')}<input required maxLength={100} name="title"/></label>
          <label><input type="checkbox" name="classroom"/>{t('Classroom for teachers','فصل للمدرّسين')}</label>
          <button type="submit" className="control" disabled={busy}>{t('Create','أنشئ')}</button>
        </form>
        <form onSubmit={e=>{
          e.preventDefault()
          const invite=new FormData(e.currentTarget).get('invite')
          run(async()=>{await request(api+'/join','POST',{invite});await load()})
        }}>
          <label>{t('Private invitation code','كود الدعوة الخاص')}<input required dir="ltr" name="invite"/></label>
          <button type="submit" className="control" disabled={busy}>{t('Join','انضم')}</button>
        </form>
      </div>
      <button className="control my-6" disabled={busy} onClick={()=>run(load)}>{t('Load my groups and reports','اعرض مجموعاتي والتقارير')}</button>
      <div className="actions">
        {circles?.length===0 && empty}
        {circles?.map(circle=><button className="control" disabled={busy} key={circle.id} aria-pressed={circle.id===active?.id}
          onClick={()=>run(()=>open(circle))}>{circle.title}</button>)}
      </div>
      {active && detail && <section>
        <h2>{active.title}</h2>
        {active.invite && <p>{t('Share privately','شارك الكود في الخاص')} <bdi>{active.invite}</bdi></p>}
        {active.classroom && detail.deadline && <p>{t('Competition closes','المسابقة بتخلص')} <time>{new Date(detail.deadline).toLocaleString(en?'en':'ar-EG')}</time></p>}
        {active.invite && active.classroom && <>
          <button className="control" disabled={busy} onClick={()=>{
            const rows=detail.members.map(m=>[m.id,m.correct,m.attempted].join(','))
            const csv=t('Player,Correct,Attempted','اللاعب,صح,المحاولات')+'\r\n'+rows.join('\r\n')
            const link=document.createElement('a')
            link.href=URL.createObjectURL(new Blob(['\uFEFF',csv],{type:'text/csv;charset=utf-8'}))
            link.download='class-'+active.id+'.csv'
            link.click()
            setTimeout(()=>URL.revokeObjectURL(link.href),1000)
          }}>{t('Export scores as CSV','نزّل النتايج بصيغة CSV')}</button>
          <form onSubmit={event=>{
            event.preventDefault()
            const minutes=Number(new FormData(event.currentTarget).get('minutes'))
            run(async()=>{
              await request(api+'/'+active.id+'/contest','POST',{minutes})
              await open(active)
            })
          }}>
            <label>{t('Competition duration in minutes · only new first attempts count','مدة المسابقة بالدقايق · بنحسب أول محاولة جديدة بس')}
              <input name="minutes" type="number" defaultValue={15} min={1} max={10080} required/>
            </label>
            <button className="control" disabled={busy || !detail.tasks.length}>{t('Start class competition','ابدأ مسابقة الفصل')}</button>
          </form>
        </>}
        {active.invite && active.classroom && <form onSubmit={e=>{
          e.preventDefault()
          const id=new FormData(e.currentTarget).get('id')
          run(async()=>{await request(api+'/'+active.id+'/tasks/'+id,'PUT');await open(active)})
        }}>
          <label>{t('Public question ID from Explore','رقم السؤال العام من استكشف')}<input required min={1} name="id" type="number"/></label>
          <button className="control" type="submit" disabled={busy}>{t('Assign','ضيف الواجب')}</button>
        </form>}
        {active.classroom && <>
          <h2>{t('Assignments','الواجبات')}</h2>
          {!detail.tasks.length && empty}
          {detail.tasks.map(task=><button className="control" key={task.id} disabled={busy} onClick={()=>run(async()=>{
            setQuestion(await request<Question & {id:number}>('/api/content/'+task.id))
            setFeedback(undefined)
          })}>{task.title}</button>)}
          {question && <form className="my-6" key={question.id} onSubmit={e=>{
            e.preventDefault()
            const answers=new FormData(e.currentTarget).getAll('answer').map(Number)
            run(async()=>{
              const result=await request<Feedback>('/api/learning','POST',{questionId:question.id,answers})
              await open(active)
              setQuestion(question)
              setFeedback(result)
            })
          }}>
            <strong>{question.title}</strong>
            <QuestionMedia data={question.data} en={en}/>
            {question.data.options.map((option,i)=><label key={i} className="flex! items-center">
              <input className="w-5!" disabled={!!feedback} name="answer" value={i} type={question.data.type==='MULTIPLE'?'checkbox':'radio'}/>
              {option}{feedback?.answers.includes(i)&&' ✓'}
            </label>)}
            {feedback?<p>{feedback.correct?t('Correct!','عاش!'):t('Try again later','جرّب تاني بعدين')} {feedback.explanation}</p>:
              <button className="control" type="submit" disabled={busy}>{t('Check answer','راجع الإجابة')}</button>}
          </form>}
          <h2>{t('First attempts · correct / attempted','أول محاولة • الصح من إجمالي المحاولات')}</h2>
        </>}
        {!detail.members.length && empty}
        {detail.members.map(member=><div className="actions my-3" key={member.id}>
          <bdi>{member.name}</bdi>{active.classroom && <bdi>{member.correct}/{member.attempted}</bdi>}
          <button className="control" disabled={busy} onClick={()=>run(async()=>{
            await request(api+'/'+active.id+'/members/'+member.id,'DELETE')
            if(active.invite) await open(active)
            else await load()
          })}>{active.invite?t('Remove','شيل من المجموعة'):t('Leave','سيب المجموعة')}</button>
        </div>)}
      </section>}
      <h2 id="family">{t('Family controls','إعدادات العيلة')}</h2>
      <button className="control" disabled={busy} onClick={()=>run(async()=>{
        setChildren(await request<Child[]>(api+'/children'))
      },'')}>{t('Manage linked accounts','اتحكّم في الحسابات المرتبطة')}</button>
      {children?.length===0 && <p>{t('To link a child, enter your email as guardian during registration. Sign in with this email to approve the invitation in your inbox.','عشان تربط حساب ابنك، اكتب إيميلك كولي أمر وقت تسجيله. سجّل دخول بنفس الإيميل ووافق من لينك الدعوة اللي وصلك.')}</p>}
      {children?.map(child=><section key={[child.id,child.multiplayerAllowed,child.groupsAllowed].join('-')}>
        <h3 dir="auto">{child.name}</h3>
        <form onSubmit={e=>{
          e.preventDefault()
          const data=new FormData(e.currentTarget)
          run(async()=>{
            await request(api+'/children/'+child.id,'PUT',{multiplayerAllowed:data.has('multiplayer'),groupsAllowed:data.has('groups')})
            setChildren(await request<Child[]>(api+'/children'))
          })
        }}>
          <label><input name="multiplayer" type="checkbox" defaultChecked={child.multiplayerAllowed}/>{t('Allow multiplayer games','اسمح باللعب الجماعي')}</label>
          <label><input name="groups" type="checkbox" defaultChecked={child.groupsAllowed}/>{t('Allow private groups','اسمح بالمجموعات الخاصة')}</label>
          <button type="submit" className="control" disabled={busy}>{t('Save permissions','احفظ الصلاحيات')}</button>
        </form>
      </section>)}
      {family && <>
        <h2>{t('Linked children · correct / attempted','الأولاد المرتبطين بحسابك • الصح من المحاولات')}</h2>
        {!family.length && empty}
        {family.map((child,index)=><p key={index}>{child.name} · {child.subject} · {child.topic} <bdi>{child.correct}/{child.attempts}</bdi></p>)}
      </>}
    </details>
  </>
}

