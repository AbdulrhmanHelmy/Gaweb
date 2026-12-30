import { cookies } from 'next/headers'
import Learn from './Learn'
export default async function Page(){
  return <Learn en={(await cookies()).get('locale')?.value==='en'}/>
}
