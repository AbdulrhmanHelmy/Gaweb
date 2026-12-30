import { cookies } from 'next/headers'
import Account from './Account'

export default async function Page(){
  return <Account en={(await cookies()).get('locale')?.value==='en'}/>
}
