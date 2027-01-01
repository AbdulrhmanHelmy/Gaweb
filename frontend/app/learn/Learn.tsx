'use client'
import QuestionMedia from '../QuestionMedia'
import { useState,useEffect } from 'react'
import { Workspace,useActivity } from '../workspace'
import { request } from '../api'

type Question={image?:string,math?:string,id:number,title:string,language:string,options:string[],type:string,hint:string}
type Overview={
  practice:Question[],
  history:{title:string,correct:boolean,at:string,due:string}[],
  progress:{subject:string,topic:string,attempts:number,correct:number}[]
}
type Job={id:number,status:string,task:string,tokens:number,result?:{
  text?:string,cards?:{front:string,back:string}[],
  questions?:{prompt:string,choices:string[],answers:number[],hint:string,explanation:string}[]
}}

export default function Learn({en}:{en:boolean}){
  const t=(english:string,arabic:string)=>en?english:arabic
  const [overview,setOverview]=useState<Overview>()
  const [jobs,setJobs]=useState<Job[]>([])
  const [banks,setBanks]=useState<{id:number,title:string,editable:boolean}[]>([])
  const [bankPage,setBankPage]=useState(0)
  const [moreBanks,setMoreBanks]=useState(false)
  async function loadBanks(page:number){
    const rows=await request<typeof banks>('/api/content?kind=BANK&page='+page)
    setBanks(previous=>[...(page ? previous : []),...rows.filter(bank=>bank.editable)])
    setBankPage(page+1)
    setMoreBanks(rows.length===100)
  }
  const [feedback,setFeedback]=useState('')
  const {run,busy,status}=useActivity(en)
  const ai='/api/ai'
  const study='/api/learning'
  const reload=async()=>setOverview(await request<Overview>(study))
  const refresh=async()=>setJobs(await request<Job[]>(ai))
  useEffect(()=>{run(async()=>{await reload();await refresh()},'')},[])
  const active=(job:Job)=>['QUEUED','RUNNING'].includes(job.status)
  useEffect(()=>{
    if(!jobs.some(active)) return
    const timer=setTimeout(()=>run(refresh,''),3500)
    return ()=>clearTimeout(timer)
  },[jobs])
  const q=overview?.practice[0]
  const tasks={QUESTIONS:t('Questions','أسئلة'),TUTOR:t('Tutor','مدرّس'),FLASHCARDS:t('Flashcards','كروت مراجعة'),EXPLAIN:t('Explain','شرح')}
  const states:Record<string,string>={QUEUED:t('Queued','في الدور'),RUNNING:t('Working','شغّال'),DONE:t('Ready','جاهز'),CANCELLED:t('Cancelled','اتلغى'),FAILED:t('Failed','فشل')}
  const correct=t('Correct','صح')
  const wrong=t('Try again','جرّب تاني')
  return <Workspace en={en} title={t('Learning lab','وقت التمرين')}>
    <output>{status}</output>
    <section>
      <h2>{t('Due for review','مراجعة النهارده')}</h2>
      {feedback && <p dir="auto">{feedback}</p>}
      {q?<form key={q.id} dir={q.language==='ar'?'rtl':'ltr'} onSubmit={e=>{
        e.preventDefault()
        const answers=new FormData(e.currentTarget).getAll('answer').map(Number)
        run(async()=>{
          const result=await request<{correct:boolean,answers:number[],explanation:string}>(study,'POST',{questionId:q.id,answers})
          setFeedback([result.correct?correct:wrong,q.title,result.answers.map(i=>q.options[i]).join(' · '),result.explanation].join(' — '))
          await reload()
        },'')
      }}>
        <strong>{q.title}</strong>
        <QuestionMedia data={q} en={en}/>
        {q.options.map((option,i)=><label key={i} className="actions"><input type={q.type==='MULTIPLE'?'checkbox':'radio'} name="answer" value={i}/>{option}</label>)}
        {q.hint && <details><summary>{t('Hint','تلميح')}</summary>{q.hint}</details>}
        <button disabled={busy} className="control" type="submit">{t('Check answer','راجع إجابتي')}</button>
      </form>:overview && t('No questions due.','مفيش أسئلة للمراجعة دلوقتي.')}
    </section>
    <details><summary>{t('Accuracy by subject and topic','نسبة الصح في كل مادة وموضوع')}</summary>
      {overview?.progress.map((row,i)=><div key={i}>{row.subject} · {row.topic} · {row.correct}/{row.attempts} ({Math.round(row.correct*100/row.attempts)}%)</div>)}
      {overview?.progress.length===0 && t('No attempts yet','لسه مجربتش')}
    </details>
    <details><summary>{t('Practice history and mistakes','محاولاتك وأخطاؤك')}</summary>
      {overview?.history.map((row,i)=><section key={i}>{row.title} · {row.correct?correct:wrong}
        <div>{new Date(row.at).toLocaleString(en?'en':'ar-EG')} · {t('Next review','المراجعة الجاية')} {new Date(row.due).toLocaleString(en?'en':'ar-EG')}</div>
      </section>)}
      {overview?.history.length===0 && t('No attempts yet','لسه مجربتش')}
    </details>
    <section>
      <h2 id="generate">{t('AI studio','استوديو الذكاء الاصطناعي')}</h2>
      <form onSubmit={e=>{
        e.preventDefault()
        const body=new FormData(e.currentTarget)
        for(const key of ['hints','explanations']) body.set(key,String(body.has(key)))
        run(async()=>{await request(ai,'POST',body);await refresh()})
      }}>
        <label>{t('Task','المهمة')}<select name="task">{Object.entries(tasks).map(([key,label])=><option key={key} value={key}>{label}</option>)}</select></label>
        <label>{t('Passage, topic or question with source. Remove personal details before sending to the provider.','نص أو موضوع أو سؤال مع المصدر. شيل البيانات الشخصية قبل الإرسال لمقدم الخدمة.')}<textarea name="source" maxLength={16000} rows={4} dir="auto"/></label>
        <label>{t('Optional file up to 900 KB','ملف اختياري لحد ٩٠٠ كيلوبايت')}<input type="file" name="file" accept=".pdf,.docx,.txt,.jpg,.jpeg,.png"/></label>
        <label>{t('Number','العدد')}<input type="number" name="count" min={1} max={20} defaultValue={3} required/></label>
        <label>{t('Language','اللغة')}<select name="language" defaultValue={en?'en':'ar'}><option value="ar">العربية</option><option value="en">English</option></select></label>
        <label>{t('Type','النوع')}<select name="type"><option value="MCQ">{t('Single choice','اختيار واحد')}</option><option value="MULTIPLE">{t('Multiple answers','أكتر من إجابة')}</option><option value="BOOLEAN">{t('True or false','صح أو غلط')}</option></select></label>
        <label>{t('Difficulty','الصعوبة')}<select name="difficulty"><option value="EASY">{t('Easy','سهل')}</option><option value="MEDIUM">{t('Medium','متوسط')}</option><option value="HARD">{t('Hard','صعب')}</option></select></label>
        <label><input type="checkbox" name="hints"/>{t('Hints','تلميحات')}</label>
        <label><input type="checkbox" name="explanations"/>{t('Explanations','شرح')}</label>
        <button type="submit" disabled={busy} className="control">{t('Generate','ابدأ')}</button>
      </form>
    </section>
    <button className="control" onClick={()=>run(refresh)}>{t('Refresh jobs','حدّث الطلبات')}</button>
    {jobs.map(job=><section key={job.id}>
      <h2>{tasks[job.task as keyof typeof tasks]} · {states[job.status]}</h2>
      {t('Tokens','وحدات الاستخدام')} {job.tokens}
      {active(job) && <button disabled={busy} className="control" onClick={()=>run(async()=>{await request(ai+'/'+job.id,'DELETE');await refresh()})}>{t('Cancel','إلغاء')}</button>}
      {job.result?.text && <p dir="auto">{job.result.text}</p>}
      {job.result?.cards?.map((card,i)=><details key={i} dir="auto"><summary>{card.front}</summary>{card.back}</details>)}
      {job.result?.questions?.map((draft,i)=><details key={i} onToggle={event=>{
        if(event.currentTarget.open && !bankPage) run(()=>loadBanks(0),'')
      }}>
        <summary>{draft.prompt}</summary>
        <form onSubmit={e=>{
          e.preventDefault()
          const fields=new FormData(e.currentTarget)
          const answers=fields.getAll('answer').map(Number)
          if(!answers.length){
            const first=e.currentTarget.querySelector<HTMLInputElement>('input[name="answer"]')
            first?.setCustomValidity(t('Select a correct answer.','اختار إجابة صح.'))
            first?.reportValidity()
            first?.setCustomValidity('')
            return
          }
          run(async()=>request('/api/content','POST',{
            parentId:fields.get('bank')?Number(fields.get('bank')):null,
            title:fields.get('title'),kind:'QUESTION',language:fields.get('language'),visibility:'PRIVATE',published:false,
            data:{type:answers.length>1?'MULTIPLE':'MCQ',options:fields.getAll('option'),answers,hint:fields.get('hint'),explanation:fields.get('explanation'),aiGenerated:true}
          }),t('Draft saved to studio','حفظنا المسودة في الاستوديو'))
        }}>
          <label>{t('Question bank','بنك الأسئلة')}<select name="bank">
            <option value="">{t('Studio drafts','مسودات الاستوديو')}</option>
            {banks.map(bank=><option key={bank.id} value={bank.id}>{bank.title}</option>)}
          </select></label>
          {moreBanks && <button type="button" className="control" disabled={busy}
            onClick={()=>run(()=>loadBanks(bankPage),'')}>{t('More banks','بنوك أسئلة أكتر')}</button>}
          <label>{t('Question','سؤال')}<textarea name="title" defaultValue={draft.prompt} required maxLength={1000}/></label>
          <label>{t('Language','اللغة')}<select name="language" defaultValue={/[ء-ي]/.test(draft.prompt)?'ar':'en'}><option value="ar">العربية</option><option value="en">English</option></select></label>
          {draft.choices.map((option,n)=><div className="actions" key={n}>
            <input type="checkbox" name="answer" value={n} aria-label={t('Correct ','صح ')+(n+1)} defaultChecked={draft.answers.includes(n)}/>
            <input name="option" defaultValue={option} maxLength={500} aria-label={t('Option ','اختيار ')+(n+1)} required/>
          </div>)}
          <label>{t('Hint','تلميح')}<input name="hint" defaultValue={draft.hint}/></label>
          <label>{t('Explanation','الشرح')}<textarea name="explanation" defaultValue={draft.explanation}/></label>
          <button type="submit" disabled={busy} className="control">{t('Approve as private draft','احفظ كمسودة خاصة')}</button>
        </form>
      </details>)}
    </section>)}
  </Workspace>
}
