import { cookies } from 'next/headers'
import Rewards from './Rewards'

export default async function Page(){
  return <Rewards en={(await cookies()).get('locale')?.value==='en'}/>
}
