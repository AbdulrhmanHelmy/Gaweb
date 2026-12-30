import { cookies } from 'next/headers'
import Studio from './Studio'

export default async function Page(){
  return <Studio en={(await cookies()).get('locale')?.value==='en'}/>
}
