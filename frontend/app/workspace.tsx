'use client'
import { useState } from 'react'

export function useActivity(en:boolean){
  const [status,setStatus] = useState('')
  const [busy,setBusy] = useState(false)
  async function run(action:()=>Promise<void>, success=en?'Done':'تمام'){
    setBusy(true)
    setStatus(en?'Working…':'ثواني…')
    try {
      await action()
      setStatus(success)
    } catch(error) {
      const code = error instanceof Error ? error.message : ''
      if (['401','403'].includes(code)) setStatus(en?'Sign in and check your permissions.':'سجّل دخولك واتأكد من صلاحياتك.')
      else if (code==='409') setStatus(en?'Conflict. Reload and try again.':'في تعارض. حدّث الصفحة وجرب تاني.')
      else setStatus(en?'Could not finish. Check your entries and connection.':'مقدرناش نكمّل. راجع البيانات والاتصال.')
    } finally {
      setBusy(false)
    }
  }
  return {run,busy,status}
}

export function Workspace({en,title,children}:{en:boolean,title:string,children:React.ReactNode}){
  return <>
    <header className="h-auto! py-4">
      <nav className="flex gap-2 flex-wrap">
        <a href="/" className="control"><img src="/icon.svg" width="26" alt=""/>{en?'Gaweb':'جاوب'}</a>
        <a href="/account" className="control">{en?'Account':'حسابي'}</a>
        <a href="/studio" className="control">{en?'My library':'مكتبتي'}</a>
        <a href="/play" className="control">{en?'Play':'العب'}</a>
        <a href="/rewards" className="control">{en?'Rewards':'المكافآت'}</a>
        <a href="/learn" className="control">{en?'Learn':'اتعلّم'}</a>
        <a href="/community" className="control">{en?'Community':'المجتمع'}</a>
        <button className="control" onClick={()=>{
          document.cookie='locale='+(en?'ar':'en')+';path=/;max-age=31536000;SameSite=Lax'
          location.reload()
        }}>{en?'العربية':'English'}</button>
      </nav>
    </header>
    <main className="workspace"><h2>{title}</h2>{children}</main>
  </>
}

