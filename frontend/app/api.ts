export async function request<T = void>(path:string, method='GET', body?:unknown):Promise<T> {
  const headers = new Headers()
  if (method !== 'GET') {
    const {token} = await request<{token:string}>('/api/auth/csrf')
    headers.set('X-CSRF-TOKEN', token)
    if (!(body instanceof FormData)) headers.set('Content-Type','application/json')
  }
  const response = await fetch(path,{method, headers, body:body instanceof FormData?body:JSON.stringify(body), cache:'no-store'})
  if (!response.ok) throw new Error(String(response.status))
  const result = await response.text()
  return result ? JSON.parse(result) : undefined as T
}
