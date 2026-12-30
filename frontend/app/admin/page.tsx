import {cookies} from 'next/headers'
import Admin from './Admin'
export default async function Page(){
  return <Admin en={(await cookies()).get('locale')?.value==='en'}/>
}
