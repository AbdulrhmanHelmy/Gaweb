'use client'
import {useEffect,useRef} from 'react'
import 'katex/dist/katex.min.css'

type Media={math?:string,image?:string}

export default function QuestionMedia({data,en}:{data?:Media,en:boolean}){
  const formula=useRef<HTMLDivElement>(null)
  const expression=data?.math
  useEffect(()=>{
    if(!expression || expression.length>1000) return
    let active=true
    import('katex').then(({default:katex})=>{
      if(active && formula.current){
        katex.render(expression,formula.current,{displayMode:true,throwOnError:false,trust:false,maxExpand:200,maxSize:10})
      }
    }).catch(()=>{
      if(active && formula.current) formula.current.textContent=expression
    })
    return ()=>{active=false}
  },[expression])
  return <>
    {expression && <div key={expression} className="overflow-x-auto" dir="ltr" ref={formula}>{expression}</div>}
    {data?.image?.startsWith('https://') && <img className="my-3 object-contain" referrerPolicy="no-referrer"
      src={data.image} alt={en?'Question illustration':'صورة السؤال'}/>}
  </>
}
