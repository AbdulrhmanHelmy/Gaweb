import { cookies } from 'next/headers'
import Arena from './Arena'
export default async function Page(){
  return <Arena en={(await cookies()).get('locale')?.value==='en'}/>
}
