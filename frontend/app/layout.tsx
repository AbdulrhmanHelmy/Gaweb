import { cookies } from 'next/headers'
import '@fontsource-variable/cairo'
import '@fontsource-variable/outfit'
import './style.css'

export const metadata = {title: 'Gaweb | جاوب'}

export default async function Layout({children}:{children:React.ReactNode}) {
  const english = (await cookies()).get('locale')?.value === 'en'
  return <html lang={english?'en':'ar-EG'} dir={english?'ltr':'rtl'}><body>{children}</body></html>
}
