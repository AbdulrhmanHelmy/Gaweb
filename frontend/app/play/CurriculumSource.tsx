import {useEffect,useState} from 'react'
import {request} from '../api'

type Node={id:number,nameEn:string,nameAr:string,playableCount:number,hasChildren:boolean}

export default function CurriculumSource({en}:{en:boolean}){
  const t=(english:string,arabic:string)=>en?english:arabic
  const [path,setPath]=useState<Node[]>([])
  const [rows,setRows]=useState<Node[]>([])
  const [status,setStatus]=useState<'loading'|'ready'|'error'>('loading')
  const [page,setPage]=useState(0)
  const parent=path.at(-1)
  const label=(node:Node)=>en?node.nameEn:node.nameAr
  useEffect(()=>{
    let active=true
    setStatus('loading')
    const endpoint=parent?'children?parentId='+parent.id+'&':'grades?'
    request<Node[]>('/api/curriculum/'+endpoint+'page='+page).then(list=>{
      if(active){
        setRows(list)
        setStatus('ready')
      }
    }).catch(()=>{if(active)setStatus('error')})
    return ()=>{active=false}
  },[parent,page])
  function navigate(next:Node[]){
    setPage(0)
    setPath(next)
  }
  return <fieldset className="grid gap-3">
    <legend>{t('Choose a grade, then a subject or lesson','اختار الصف وبعده المادة أو الدرس')}</legend>
    <div className="actions">
      <button type="button" className="control" onClick={()=>navigate([])}>{t('Grades','الصفوف')}</button>
      {path.map((node,index)=><button className="control" type="button" key={node.id} onClick={()=>navigate(path.slice(0,index+1))}>{label(node)}</button>)}
    </div>
    {status==='loading' && <p>{t('Loading lessons…','بنحمّل الدروس…')}</p>}
    {status==='error' && <p role="alert">{t('Could not load lessons. Choose another grade.','مقدرناش نحمّل الدروس. اختار صف تاني.')}</p>}
    {status==='ready' && <>
      {rows.length>0 && <select aria-label={t('Next level','المستوى اللي بعده')} value="" onChange={e=>{
        const chosen=rows.find(row=>row.id===Number(e.target.value))
        if(chosen) navigate([...path,chosen])
      }}>
        <option value="" disabled>{t('Explore a section','اختار قسم')}</option>
        {rows.map(row=><option key={row.id} value={row.id}>{label(row)} · {row.playableCount}</option>)}
      </select>}
      <div className="actions">
        {page>0 && <button type="button" className="control" onClick={()=>setPage(page-1)}>{t('Previous','السابق')}</button>}
        {rows.length===50 && <button type="button" className="control" onClick={()=>setPage(page+1)}>{t('More','المزيد')}</button>}
      </div>
      {parent && <p role="status">{parent.playableCount
        ? t('Playable questions in this section','الأسئلة المتاحة في القسم ده')+' · '+parent.playableCount
        : t('No playable questions here. Try a different section.','مفيش أسئلة متاحة هنا. جرّب قسم تاني.')}</p>}
    </>}
    <select name="sourceId" required aria-label={t('Play selection','الجزء اللي هتلعبه')} value={parent?.playableCount?parent.id:''} onChange={()=>{}}>
      <option value="">{t('Select content above','اختار المحتوى من فوق')}</option>
      {parent && parent.playableCount>0 && <option value={parent.id}>{label(parent)} · {Math.min(30,parent.playableCount)}</option>}
    </select>
  </fieldset>
}
