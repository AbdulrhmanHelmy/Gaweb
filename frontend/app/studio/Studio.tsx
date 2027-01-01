'use client'
import QuestionMedia from '../QuestionMedia'
import { useEffect,useState } from 'react'
import { request } from '../api'
import { Workspace,useActivity } from '../workspace'

const kinds = ['BANK','FOLDER','QUESTION','QUIZ','CURRICULUM'] as const
type Kind = typeof kinds[number]
export type Item = {
  id?:number,kind:Kind,title:string,language:string,visibility:string,published:boolean,
  parentId:number|null,version:number,editable:boolean,
  data:{options?:string[],answers?:number[],type?:string,tags?:string[],questions?:number[],
    hint?:string,explanation?:string,math?:string,image?:string,difficulty?:string,
    topic?:string,subject?:string,reusable?:boolean}
}

export default function Studio({en}:{en:boolean}){
  const t=(english:string,arabic:string)=>en?english:arabic
  const names={BANK:t('Topic','موضوع'),FOLDER:t('Folder','مجلد'),QUESTION:t('Question','سؤال'),QUIZ:t('Quiz','اختبار'),CURRICULUM:t('Curriculum','المنهج')}
  const [items,setItems]=useState<Item[]>([])
  const [nextPage,setNextPage]=useState(0)
  const [more,setMore]=useState(false)
  const [minor,setMinor]=useState<boolean>()
  const [editor,setEditor]=useState<Item>()
  const [filter,setFilter]=useState('')
  const [search,setSearch]=useState('')
  const [history,setHistory]=useState<Item[]>([])
  const [selected,setSelected]=useState<number[]>([])
  const {run,busy,status}=useActivity(en)
  const api='/api/content'
  async function load(page=0){
    const rows=await request<Item[]>(api+'?page='+page)
    setItems(previous=>page===0?rows:[...previous,...rows.filter(row=>!previous.some(item=>item.id===row.id))])
    setNextPage(page+1)
    setMore(rows.length===100)
    if(page===0) setSelected([])
  }
  useEffect(()=>{
    request<{minor:boolean}>('/api/auth/me').then(profile=>setMinor(profile.minor)).catch(()=>setMinor(true))
    run(async()=>{
      const id=new URLSearchParams(location.search).get('id')
      if(id && /^\d+$/.test(id)) setEditor(await request<Item>(api+'/'+id))
      await load()
    },'')
  },[])
  const visible=items.filter(item=>(!filter||item.kind===filter) && [item.title,...(item.data.tags||[])].join(' ').toLowerCase().includes(search.toLowerCase()))
  function edit(item:Item){
    setHistory([])
    setEditor(item)
    window.scrollTo(0,0)
  }
  function save(form:FormData){
    if(!editor) return
    const value=(key:string)=>String(form.get(key)||'').trim()
    const item:Item={...editor,title:value('title'),parentId:Number(value('parentId'))||null,
      language:value('language'),visibility:minor!==false?'PRIVATE':value('visibility'),published:form.has('published')}
    if(item.kind==='QUESTION'){
      item.data={...item.data,type:value('type'),answers:form.getAll('answer').map(Number),
        options:form.getAll('option').map(v=>String(v).trim()),tags:value('tags').split(',').map(s=>s.trim()).filter(Boolean),
        hint:value('hint'),explanation:value('explanation'),math:value('math'),image:value('image'),
        subject:value('subject'),topic:value('topic'),difficulty:value('difficulty'),reusable:form.has('reusable')}
    }
    if(item.kind==='QUIZ') item.data.questions=form.getAll('questions').map(Number)
    run(async()=>{
      await request(item.id?api+'/'+item.id:api,item.id?'PUT':'POST',item)
      setEditor(undefined)
      await load()
    })
  }
  const data=editor?.data
  const options=data?.options||['','']
  function changeOptions(next:string[]){
    if(editor) setEditor({...editor,data:{...data,options:next}})
  }
  return <Workspace en={en} title={t('My library','مكتبتي')}>
    <output>{status}</output>
    {editor ? <section>
      <div className="actions">
        <h2>{names[editor.kind]} · {editor.id ? editor.title : t('New','جديد')}</h2>
        <button className="control" onClick={()=>setEditor(undefined)}>{t('Back','رجوع')}</button>
      </div>
      <form key={editor.id} onSubmit={e=>{e.preventDefault();save(new FormData(e.currentTarget))}}>
        <fieldset disabled={!editor.editable || busy} className="grid gap-4 min-w-0">
          <label>{editor.kind==='QUESTION'?t('Prompt','نص السؤال'):t('Title','العنوان')}<textarea required name="title" dir="auto" defaultValue={editor.title} maxLength={1000}/></label>
          <label>{t('Content language','لغة المحتوى')}<select name="language" defaultValue={editor.language}><option value="ar">العربية</option><option value="en">English</option></select></label>
          <label>{t('Parent folder or topic','المجلد أو الموضوع الرئيسي')}<select name="parentId" defaultValue={editor.parentId||''}>
            <option value="">{t('Top level','المستوى الأول')}</option>
            {items.filter(i=>i.id!==editor.id && ['BANK','CURRICULUM','FOLDER'].includes(i.kind)).map(i=><option key={i.id} value={i.id}>{i.title}</option>)}
          </select></label>
          {editor.kind==='QUESTION' && <>
            <label>{t('Type','النوع')}<select name="type" defaultValue={data?.type}>
              <option value="MCQ">{t('One answer','إجابة واحدة')}</option>
              <option value="MULTIPLE">{t('Multiple answers','أكتر من إجابة')}</option>
              <option value="BOOLEAN">{t('True or false','صح أو غلط')}</option>
            </select></label>
            <strong>{t('Tick correct answers','علّم على الإجابات الصح')}</strong>
            {options.map((option,index)=><div className="actions" key={index}>
              <input type="checkbox" name="answer" value={index} aria-label={t('Correct ','صح ')+(index+1)} defaultChecked={data?.answers?.includes(index)}/>
              <input name="option" dir="auto" aria-label={t('Option ','اختيار ')+(index+1)} defaultValue={option} required maxLength={500}/>
            </div>)}
            <div className="actions">
              {options.length<12 && <button className="control" type="button" onClick={()=>changeOptions([...options,''])}>{t('Add option','زوّد اختيار')}</button>}
              {options.length>2 && <button className="control" type="button" onClick={()=>changeOptions(options.slice(0,-1))}>{t('Remove last','شيل آخر اختيار')}</button>}
            </div>
            <label>{t('Difficulty','الصعوبة')}<select name="difficulty" defaultValue={data?.difficulty}>
              <option value="EASY">{t('Easy','سهل')}</option><option value="MEDIUM">{t('Medium','متوسط')}</option><option value="HARD">{t('Hard','صعب')}</option>
            </select></label>
            {([['subject',t('Subject','المادة')],['topic',t('Topic','الموضوع')],['hint',t('Hint','تلميح')],['explanation',t('Explanation','الشرح')],['math',t('Math expression','تعبير رياضي')],['image',t('Image URL (HTTPS)','رابط الصورة (HTTPS)')],['tags',t('Tags separated by commas','وسوم بينها فاصلة إنجليزي')]] as const).map(([field,label])=>
              <label key={field}>{label}<input type={field==='image'?'url':'text'} name={field} defaultValue={field==='tags'?data?.tags?.join(', '):data?.[field]} dir="auto"/></label>)}
            <QuestionMedia data={data} en={en}/>
            <label><input type="checkbox" name="reusable" defaultChecked={data?.reusable}/>{t('Allow copies','اسمح بالنسخ')}</label>
          </>}
          {editor.kind==='QUIZ' && <>
            <strong>{t('Choose questions','اختار الأسئلة')}</strong>
            {items.filter(i=>i.kind==='QUESTION').map(i=><label key={i.id}><input type="checkbox" name="questions" value={i.id} defaultChecked={data?.questions?.includes(i.id!)}/>{i.title}</label>)}
          </>}
          {minor!==false?<p>{t('Younger players can only save private drafts.','اللاعيبة تحت ١٨ سنة يقدروا يحفظوا مسودات خاصة بس.')}</p>:<>
          <label>{t('Access','مين يقدر يشوفه')}<select name="visibility" defaultValue={editor.visibility}>
            <option value="PRIVATE">{t('Private','خاص')}</option><option value="PUBLIC">{t('Public','الكل')}</option>
            <option value="UNLISTED">{t('Anyone with link','أي حد معاه الرابط')}</option><option value="RESTRICTED">{t('Invited only','المدعوين بس')}</option>
          </select></label>
          <label><input type="checkbox" name="published" defaultChecked={editor.published}/>{t('Publish','انشر')}</label></>}
          {editor.editable && <button type="submit" className="control">{t('Save','احفظ')}</button>}
        </fieldset>
      </form>
      {editor.id && <div className="actions mt-5">
        <button className="control" onClick={()=>run(async()=>navigator.clipboard.writeText(location.origin+'/studio?id='+editor.id))}>{t('Copy link','انسخ الرابط')}</button>
        <button className="control" onClick={()=>run(async()=>{await request(api+'/'+editor.id+'/copy','POST');await load();setEditor(undefined)})}>{t('Duplicate','اعمل نسخة')}</button>
        {editor.editable && <button className="control" onClick={()=>run(async()=>setHistory(await request<Item[]>(api+'/'+editor.id+'/versions')))}>{t('Version history','النسخ القديمة')}</button>}
      </div>}
      {history.map(entry=><details key={entry.version}><summary>{entry.version} · {entry.title}</summary><ul>{entry.data.options?.map((option,i)=><li dir="auto" key={i}>{entry.data.answers?.includes(i)?'✓ ':''}{option}</li>)}</ul></details>)}
      {minor===false && editor.editable && editor.id && editor.visibility==='RESTRICTED' && <details><summary>{t('Manage access','إدارة الصلاحيات')}</summary>
        <form onSubmit={e=>{
          e.preventDefault()
          const emails=String(new FormData(e.currentTarget).get('emails')).split(',').map(s=>s.trim()).filter(Boolean)
          run(async()=>request(api+'/'+editor.id+'/access','PUT',{emails}))
        }}>
          <label>{t('Replace entire email list, comma separated','بدّل قائمة الإيميلات كلها، افصل بفاصلة إنجليزي')}<textarea name="emails"/></label>
          <button type="submit" className="control" disabled={busy}>{t('Replace list','بدّل القائمة')}</button>
        </form>
      </details>}
    </section> : <>
      <div className="actions">
        <a className="control" href="/learn#generate">{t('Draft questions with AI','حضّر أسئلة بالذكاء الاصطناعي')}</a>
        {kinds.map(kind=><button key={kind} className="control" onClick={()=>edit({kind,title:'',language:en?'en':'ar',published:false,visibility:'PRIVATE',version:0,parentId:null,editable:true,data:{}})}>+ {names[kind]}</button>)}
      </div>
      <details><summary>{t('Import JSON','استورد ملف JSON')}</summary>
        <p>{t('Include all quiz questions in the same file. Up to 100 items, 2 MB.','حط كل أسئلة الاختبار في نفس الملف. لحد ١٠٠ عنصر و٢ ميجابايت.')}</p>
        <input type="file" accept=".json" onChange={event=>{
          const file=event.target.files?.[0]
          if(file) run(async()=>{
            if(file.size>2000000) throw new Error('413')
            const rows:Item[]=JSON.parse(await file.text())
            await request(api+'/import','POST',rows)
            await load()
          })
        }}/>
      </details>
      <label>{t('Search titles and tags','دوّر بالعنوان أو الوسم')}<input type="search" value={search} onChange={e=>setSearch(e.target.value)}/></label>
      <label>{t('Filter','فلتر')}<select value={filter} onChange={e=>setFilter(e.target.value)}><option value="">{t('All','الكل')}</option>{kinds.map(kind=><option key={kind} value={kind}>{names[kind]}</option>)}</select></label>
      {selected.length>0 && <div className="actions mt-4">
        <button className="control" onClick={()=>{
          const rows=items.filter(i=>selected.includes(i.id!))
          const url=URL.createObjectURL(new Blob([JSON.stringify(rows)],{type:'application/json'}))
          const anchor=document.createElement('a')
          anchor.href=url
          anchor.download='gaweb.json'
          anchor.click()
          URL.revokeObjectURL(url)
        }}>{t('Export JSON','نزّل ملف JSON')}</button>
        {(minor===false?[true,false]:[false]).map(published=><button className="control" key={String(published)} disabled={busy} onClick={()=>run(async()=>{
          const rows=items.filter(i=>selected.includes(i.id!)).map(i=>({...i,published}))
          await request(api+'/bulk','POST',rows)
          await load()
        })}>{published?t('Publish selection','انشر اللي اخترته'):t('Move to drafts','رجّع لمسودات')}</button>)}
      </div>}
      {!visible.length && !busy && <p>{t('No items found.','مفيش محتوى هنا لسه.')}</p>}
      {visible.map(item=><section key={item.id} dir={item.language==='ar'?'rtl':'ltr'}>
        <div className="actions">
          {item.editable && <input type="checkbox" aria-label={item.title} checked={selected.includes(item.id!)} onChange={e=>setSelected(e.target.checked?[...selected,item.id!]:selected.filter(id=>id!==item.id))}/>}
          <button className="text-start font-bold" onClick={()=>edit(item)}>{item.title}</button>
          {item.kind==='BANK' && item.editable && <>
            <button className="control" onClick={()=>edit({kind:'QUESTION',title:'',language:item.language,
              published:false,visibility:'PRIVATE',version:0,parentId:item.id!,editable:true,data:{}})}>
              {t('Add question','ضيف سؤال')}
            </button>
            <a className="control" href={'/play?topic='+item.id}>{t('Play topic','العب الموضوع')}</a>
            {minor===false && <button className="control" disabled={busy || !items.some(q=>q.kind==='QUESTION' && q.parentId===item.id && selected.includes(q.id!))} onClick={()=>run(async()=>{
              const questions=items.filter(q=>q.kind==='QUESTION' && q.parentId===item.id && selected.includes(q.id!)).map(q=>q.id)
              if(!questions.length) throw new Error("400")
              if(!confirm(t('Make the topic and selected questions public?','تنشر الموضوع والأسئلة اللي اخترتها للكل؟'))) return
              await request('/api/topics/'+item.id+'/publish','POST',{version:item.version,questions})
              await load()
            })}>{t('Publish selected questions','انشر الأسئلة المختارة')}</button>}
          </>}
        </div>
        <div dir={en?'ltr':'rtl'} className="text-violet-200 mt-2">{names[item.kind]} · {item.published?t('Published','منشور'):t('Draft','مسودة')} · {item.version}</div>
      </section>)}
      {more && <button className="control" disabled={busy} onClick={()=>run(()=>load(nextPage),'')}>{t('Load more','عرض أكتر')}</button>}
    </>}
  </Workspace>
}
