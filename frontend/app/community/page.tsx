import { cookies } from 'next/headers'
import Community from './Community'

export default async function Page(){
  return <Community en={(await cookies()).get('locale')?.value==='en'}/>
}
