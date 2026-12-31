'use client'
import { useState,useEffect } from 'react'
import { request } from '../api'
import { useActivity,Workspace } from '../workspace'

type Profile = {name:string,email:string,role:string,avatar:string,publicProfile:boolean,minor:boolean}
type Action = 'login'|'register'|'recover'|'verify'|'consent'|'reset'|'me'|'logout'|'delete'

export default function Account({en}:{en:boolean}){
  const labels = en ? {
    login:'Sign in',register:'Create account',recover:'Forgot password',verify:'Verify email',consent:'Approve as guardian',
    reset:'Reset password',me:'Save profile',logout:'Sign out',delete:'Delete account',title:'Your account',
    email:'Email',password:'Password (12–64 characters)',name:'Display name',minor:'I’m under 18',
    guardian:'Guardian email',avatar:'Avatar',visible:'Show profile publicly',confirm:'Permanently delete your account?',
    sent:'Check your email for next steps. Younger players also need guardian consent.', loading:'Loading…',
    role:'Role',parent:'Sign in with your parent account to approve.'
  } : {
    login:'تسجيل الدخول',register:'اعمل حساب',recover:'نسيت كلمة السر',verify:'أكد الإيميل',consent:'وافق كولي أمر',
    reset:'غيّر كلمة السر',me:'احفظ بياناتك',logout:'تسجيل الخروج',delete:'امسح الحساب',title:'حسابك',
    email:'الإيميل',password:'كلمة السر (من ١٢ لـ ٦٤ حرف)',name:'اسمك على جاوب',minor:'سني أقل من ١٨ سنة',
    guardian:'إيميل ولي الأمر',avatar:'صورتك الرمزية',visible:'خلّي حسابي ظاهر للكل',confirm:'تمسح حسابك نهائي؟',
    sent:'راجع إيميلك عشان تكمّل. لو أقل من ١٨ سنة محتاج موافقة ولي أمرك كمان.',loading:'بنحمّل…',
    role:'الدور',parent:'سجّل دخول بحساب ولي الأمر عشان توافق.'
  }
  const [user,setUser]=useState<Profile|null>()
  const [mode,setMode]=useState<Action>('login')
  const [minor,setMinor]=useState(false)
  const [token,setToken]=useState('')
  const {busy,status,run}=useActivity(en)
  useEffect(()=>{
    const params = new URLSearchParams(location.search)
    for(const action of ['reset','verify','consent'] as const){
      if(params.get(action)){
        setToken(params.get(action)!)
        setMode(action)
        break
      }
    }
    request<Profile>('/api/auth/me').then(setUser).catch(()=>setUser(null))
  },[])
  const link = ['verify','reset','consent'].includes(mode)
  const action = mode==='consent' && !user ? 'login' : user && !link ? 'me' : mode
  function submit(next:Action,form:FormData){
    if(next==='delete' && !window.confirm(labels.confirm)) return
    const body:Record<string,unknown>=Object.fromEntries(form)
    if(next==='register') body.minor=minor
    if(next==='me') body.publicProfile=form.has('publicProfile')
    if(link && next!=='login') body.token=token
    run(async()=>{
      const endpoint=next==='delete'?'me':next
      const method=next==='delete'?'DELETE':next==='me'?'PUT':'POST'
      await request('/api/auth/'+endpoint,method,body)
      if(next==='login'||next==='me') setUser(await request<Profile>('/api/auth/me'))
      if(['logout','delete','reset'].includes(next)) setUser(null)
      if(next==='login' && mode==='consent') return
      if(link) history.replaceState(null,'','/account')
      setMode('login')
      setMinor(false)
    },['register','recover'].includes(next)?labels.sent:undefined)
  }
  const password=<label>{labels.password}<input name="password" required type="password" minLength={12} maxLength={64} autoComplete={['reset','register'].includes(action)?'new-password':'current-password'}/></label>
  return <Workspace en={en} title={labels.title}>
    <output>{status}</output>
    {user===undefined ? labels.loading : <section>
      {mode==='consent' && !user && <p>{labels.parent}</p>}
      {!user && !link && <div className="actions">
        {(['login','register','recover'] as const).map(key=><button className="control" key={key} aria-pressed={mode===key} onClick={()=>setMode(key)}>{labels[key]}</button>)}
      </div>}
      <h2>{action==='me'?user?.avatar+' '+user?.name:labels[action]}</h2>
      {user && <p>{user.email} · {labels.role} {en?user.role:({STUDENT:'طالب',PARENT:'ولي أمر',TEACHER:'مدرّس',CREATOR:'صانع محتوى',MODERATOR:'مشرف',ADMIN:'مدير'} as Record<string,string>)[user.role]}</p>}
      <form key={action} onSubmit={event=>{event.preventDefault();submit(action,new FormData(event.currentTarget))}}>
        {['login','register','recover'].includes(action) && <label>{labels.email}<input type="email" name="email" autoComplete="email" required/></label>}
        {['register','me'].includes(action) && <label>{labels.name}<input name="name" required maxLength={60} defaultValue={user?.name}/></label>}
        {['login','register','reset'].includes(action) && password}
        {action==='register' && <>
          <label><input type="checkbox" checked={minor} onChange={e=>setMinor(e.target.checked)}/>{labels.minor}</label>
          {minor && <p>{en?'Use the email of a verified parent account. An administrator can assign the parent role.':'اكتب إيميل حساب ولي أمر متأكّد. المدير يقدر يدي للحساب صلاحية ولي أمر.'}</p>}
          {minor && <label>{labels.guardian}<input type="email" required name="guardianEmail"/></label>}
        </>}
        {action==='me' && user && <>
          <label>{labels.avatar}<input name="avatar" required maxLength={16} defaultValue={user.avatar}/></label>
          {!user.minor && <label><input type="checkbox" name="publicProfile" defaultChecked={user.publicProfile}/>{labels.visible}</label>}
        </>}
        <button className="control" type="submit" disabled={busy}>{labels[action]}</button>
      </form>
      {user && <>
        {user.role==='PARENT' && <a className="control" href="/community#family">{en?'Family controls':'إعدادات العيلة'}</a>}
        {['ADMIN','MODERATOR'].includes(user.role) && <a href="/admin">{en?'Administration':'الإدارة'}</a>}
        <button className="control mt-5" disabled={busy} onClick={()=>submit('logout',new FormData())}>{labels.logout}</button>
        <details><summary>{labels.delete}</summary>
          <form onSubmit={e=>{e.preventDefault();submit('delete',new FormData(e.currentTarget))}}>
            {password}<button type="submit" disabled={busy} className="control">{labels.delete}</button>
          </form>
        </details>
      </>}
    </section>}
  </Workspace>
}
