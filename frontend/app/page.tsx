import { cookies } from 'next/headers'
import { Globe, ArrowDown, Brain, Swords, Trophy, Check, Zap, Rocket } from 'lucide-react'
import * as motion from 'motion/react-client'

const messages = {
  en: {
    brand:'Gaweb', switchTo:'العربية', badge:'Gaweb', account:'Account', studio:'Studio', slogan:['Play.', 'Learn.', 'Compete.'],
    intro:'Turn any topic into a game. Test your knowledge, challenge friends and climb the ranks.',
    explore:'Explore Gaweb', sample:'Sample question', heading:'Inside Gaweb',
    features:['Create your own quizzes','Challenge your friends','Climb the leaderboard']
  },
  ar: {
    brand:'جاوب', switchTo:'English', badge:'جاوب', account:'حسابي', studio:'الاستوديو', slogan:['العب.', 'اتعلم.', 'اتحدى.'],
    intro:'حوّل أي موضوع للعبة. اختبر معلوماتك، اتحدى صحابك واطلع في الترتيب.',
    explore:'اكتشف جاوب', sample:'مثال لسؤال', heading:'إيه اللي مستنيك؟',
    features:['اعمل أسئلتك','العب ضد صاحبك','اطلع في الترتيب']
  }
}

const question = {
  en:['Which planet is known as the Red Planet?', 'Venus','Mars','Jupiter','Saturn'],
  ar:['إيه الكوكب المعروف بالكوكب الأحمر؟','الزهرة','المريخ','المشتري','زحل']
}

export default async function Home() {
  const english = (await cookies()).get('locale')?.value === 'en'
  const locale = english?'en':'ar'
  const t = messages[locale]
  const [prompt,...options] = question[locale]
  async function toggle() {
    'use server'
    const jar = await cookies()
    jar.set('locale',jar.get('locale')?.value==='en'?'ar':'en',{path:'/',maxAge:31536000,sameSite:'lax'})
  }
  return <>
    <header className="flex items-center justify-between">
      <strong className="flex items-center gap-3"><img alt="" width="44" src="/icon.svg"/>{t.brand}</strong>
      <nav className="flex gap-2 flex-wrap">
        <a href="/play" className="control">{english?'Play':'العب'}</a>
        <a href="/learn" className="control">{english?'Learn':'اتعلّم'}</a>
        <a href="/account" className="control">{t.account}</a>
        <a href="/studio" className="control">{t.studio}</a>
        <form action={toggle}><button className="control"><Globe size={19}/>{t.switchTo}</button></form>
      </nav>
    </header>
    <main>
      <section className="hero">
        <div>
          <small><Zap fill="currentColor" size={17}/>{t.badge}</small>
          <h1>{t.slogan.map(word=><span key={word}>{word} </span>)}</h1>
          <p>{t.intro}</p>
          <a className="control" href="#discover">{t.explore}<ArrowDown size={20}/></a>
        </div>
        <motion.figure initial={false} whileHover={{rotate:0,y:-6}} style={{rotate:5}}>
          <Rocket className="rocket" size={88} fill="#635bff"/>
          <figcaption><Zap fill="#ffb800" color="#ffb800"/>{t.sample}</figcaption>
          <h2>{prompt}</h2>
          {options.map((option,index)=><div key={option} className={index===1?'right':''}>
            {option}{index===1 && <Check/>}
          </div>)}
        </motion.figure>
      </section>
      <section id="discover">
        <h2>{t.heading}</h2>
        <div className="grid gap-5 md:grid-cols-3">
          {[Brain,Swords,Trophy].map((Icon,i)=><article key={i}><Icon size={34}/>{t.features[i]}</article>)}
        </div>
      </section>
    </main>
  </>
}
