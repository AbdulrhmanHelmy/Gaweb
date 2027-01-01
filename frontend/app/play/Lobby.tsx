import './lobby.css'
import type {Home,Match} from './Arena'

const paths=[
 'M3 10L12 3L21 10V21H15V14H9V21H3Z',
 'M4 4H9V20H4ZM13 5L17 4L21 19L17 20Z',
 'M3 6H10L12 9H21V20H3Z',
 'M6 3H18V9Q18 16 12 16Q6 16 6 9ZM12 16V21M7 21H17M6 6H2Q2 12 7 12M18 6H22Q22 12 17 12',
 'M9 12A4 4 0 1 0 9 4A4 4 0 1 0 9 12M2 21Q2 15 9 15T16 21M17 5Q23 8 17 12M18 15Q22 16 22 21'
]
export default function Lobby({home,en,matches,enter,open,modes}:{home:Home,en:boolean,matches:Match[],enter:(id:string)=>void,open:(id:string)=>void,modes:Record<string,string>}){
 const t=(a:string,b:string)=>en?a:b
 const {user,platform,games}=home
 const leagues:Record<string,string>={BRONZE:t('Bronze','برونزي'),SILVER:t('Silver','فضي'),GOLD:t('Gold','ذهبي'),DIAMOND:t('Diamond','ماسي')}
 const nav=[t('Discover','اكتشف'),t('My library','مكتبتي'),t('Learn','اتعلّم'),t('Rewards','المكافآت'),t('Community','المجتمع')]
 const shelves=[
  [t('Competitive arena','ساحة المنافسة'),['RANKED','FRIENDLY','TEAM','TOURNAMENT','ROYALE']],
  [t('Solo adventures','مغامرات فردية'),['CLASSIC','SPEED','SURVIVAL','BOT','ADVENTURE']],
  [t('Play together','العبوا مع بعض'),['ROOM','ASYNC']],
  [t('Practice','تدريب'),['CARDS','EXAM']]
 ] as const
 const find=(id:string)=>games.find(g=>g.id===id)
 const featured=find('ROYALE')
 const daily=find('DAILY')
 const sessions=home.resumableSessions??[]
 return <div className="lobby">
  <aside>
   <a className="brand" href="/"><img src="/icon.svg" width="36" alt=""/>{t('Gaweb','جاوب')}</a>
   <nav>{['/play','/studio','/learn','/rewards','/community'].map((url,i)=><a href={url} key={url} aria-current={i===0?'page':undefined}>
    <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinejoin="round"><path d={paths[i]}/></svg>{nav[i]}
   </a>)}</nav>
  </aside>
  <div className="hub">
   <div className="strip">
    <b className="brand"><img width="28" src="/icon.svg" alt=""/>{t('Gaweb','جاوب')}</b>
    <div className="online">{platform ? <>● {platform.onlineUsers} {t('online','متصل')} · {platform.activeMatches} {t('live matches','مباراة شغالة')}</> : t('Activity unavailable','النشاط مش متاح دلوقتي')}</div>
    <button onClick={()=>{document.cookie='locale='+(en?'ar':'en')+';path=/;max-age=31536000;SameSite=Lax';location.reload()}}>{en?'العربية':'English'}</button>
    <a href="/account" className="profile"><b>{user.displayName.slice(0,1)}</b>{user.displayName}</a>
   </div>
   <div className="stats">
    {user.level!=null && <b>{t('Level','المستوى')} {user.level}</b>}
    <b>✦ {user.xp} {t('XP','خبرة')}</b>
    <b>{t('Rating','التقييم')} {user.rating}</b>
    {user.league && <b>{leagues[user.league]??user.league}</b>}
    {user.globalRank!=null && <b>{t('Rank','الترتيب')} #{user.globalRank}</b>}
    <button onClick={()=>open('join')}>{t('Join room','ادخل الأوضة')} ＋</button>
   </div>
   {featured && <div className="spotlight">
    <img src="/royale.webp" alt=""/>
    <div><b>✦ {t('FEATURED GAME','لعبة مميزة')}</b>
     <h1>{modes.ROYALE}</h1>
     <p>{en?featured.descriptionEn:featured.descriptionAr}</p>
     <button disabled={featured.availability==='LOCKED'} onClick={()=>open('ROYALE')}>{featured.availability==='LOCKED'?t('Locked','مقفول'):t('▶  Play now','▶  العب دلوقتي')}</button>
    </div>
   </div>}
   <div className="quick">
    {daily && <button disabled={daily.availability==='LOCKED'} onClick={()=>open('DAILY')}><img src="/covers/DAILY.svg" alt=""/>{modes.DAILY} <i>▶</i></button>}
    {sessions.length===0 && <div>{t('Continue playing','كمّل لعب')} · {t('No active games','مفيش ألعاب شغالة')}</div>}
    {sessions.map(s=><button key={s.code} onClick={()=>enter(s.code)}><img src={'/covers/'+s.mode+'.svg'} alt=""/>{t('Continue playing','كمّل لعب')} · {modes[s.mode]} <i>▶</i></button>)}
   </div>
   {shelves.map(([title,ids])=><div key={title}>
    <h2>{title}</h2>
    <div className="tiles">{ids.map(id=>{
     const game=find(id)
     if(!game)return null
     const locked=game.availability==='LOCKED'
     return <button key={id} data-game={id} disabled={locked} onClick={()=>open(id)}>
      <img src={'/covers/'+id+'.svg'} alt=""/>
      <strong>{en?game.nameEn:game.nameAr}</strong>
      <div>{locked?t('Multiplayer restricted','اللعب الجماعي مقفول'):en?game.descriptionEn:game.descriptionAr}</div>
     </button>
    })}</div>
   </div>)}
   <h2>{t('Recent matches','آخر الماتشات')}</h2>
   {!matches.length && t('No matches yet','لسه ملعبتش')}
   {matches.map(m=><button className="recent" key={m.code} onClick={()=>enter(m.code)}>{modes[m.mode]} · {m.score} {t('points','نقطة')} <i>{m.finished?t('Results','النتيجة'):t('Resume','كمّل')}</i></button>)}
  </div>
 </div>
}
