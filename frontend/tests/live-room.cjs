// This journey creates two users in a disposable development database.
const assert = require('node:assert/strict')
const net = require('node:net')
const { chromium } = require('@playwright/test')
let token
net
  .createServer((socket) => {
    socket.write('220 localhost SMTP\r\n')
    let buffer = '',
      sending = false
    socket.on('data', (chunk) => {
      buffer += chunk.toString()
      if (sending) {
        if (!buffer.includes('\r\n.\r\n')) return
        token = buffer.replace(/=\r\n/g, '').match(/[a-f0-9]{64}/)?.[0]
        sending = false
        buffer = ''
        socket.write('250 OK\r\n')
        return
      }
      if (!buffer.endsWith('\r\n')) return
      if (buffer.startsWith('DATA')) {
        sending = true
        socket.write('354 Send\r\n')
      } else if (buffer.startsWith('QUIT')) socket.end('221 Bye\r\n')
      else socket.write('250 OK\r\n')
      buffer = ''
    })
  })
  .listen(25299, '127.0.0.1')
;(async () => {
  const browser = await chromium.launch()
  const ctx = await browser.newContext({
    baseURL: 'http://localhost:3000/api/',
    viewport: { width: 390, height: 850 },
  })
  async function setup(ctx) {
    const api = ctx.request
    await ctx.addCookies([
      { name: 'locale', value: 'en', url: 'http://localhost:3000' },
    ])
    async function call(path, data) {
      const res = data
        ? await api.post(path, {
            data,
            headers: {
              'X-CSRF-TOKEN': (await (await api.get('auth/csrf')).json()).token,
            },
          })
        : await api.get(path)
      console.log(path.split('/')[0], res.status())
      if (!res.ok()) throw Error('Failed ' + path.split('/')[0])
      if ((await res.text()).length) return res.json()
    }
    token = undefined
    const email = crypto.randomUUID() + '@example.invalid',
      password = crypto.randomUUID()
    await call('auth/register', {
      name: 'Player',
      email,
      password,
      minor: false,
    })
    if (!token) throw Error('missing email')
    await call('auth/verify', { token })
    token = undefined
    await call('auth/recover', { email })
    assert.ok(token, 'missing recovery email')
    const replacement = crypto.randomUUID()
    await call('auth/reset', { token, password: replacement })
    await assert.rejects(call('auth/reset', { token, password }))
    await call('auth/login', { email, password: replacement })
    await call('auth/me')
    return call
  }
  const host = await setup(ctx)
  const other = await browser.newContext({
    baseURL: 'http://localhost:3000/api/',
  })
  const guest = await setup(other)
  const rooms = Number(process.env.GAWEB_TEST_ROOMS || 1)
  assert.ok(Number.isInteger(rooms) && rooms >= 1 && rooms <= 10)
  const started = performance.now()
  async function playRoom() {
    const code = await host('games', {
      mode: 'FRIENDLY',
      questions: [4],
      seconds: 30,
    })
    const path = 'games/' + code
    const page = await ctx.newPage()
    await page.goto('http://localhost:3000/account')
    await page.evaluate((code) => {
      window.live = new WebSocket('ws://' + location.host + '/api/live/' + code)
      window.live.onmessage = () =>
        (window.refreshed = (window.refreshed || 0) + 1)
    }, code)
    await page.waitForFunction(() => window.refreshed >= 1, null, {
      timeout: 5000,
    })
    await guest(path + '/join', {})
    await Promise.all([guest(path + '/ready', {}), host(path + '/ready', {})])
    await host(path + '/start', {})
    await page.waitForTimeout(4300)
    await page.waitForFunction(
      () => window.live.readyState === WebSocket.OPEN && window.refreshed >= 3,
      null,
      { timeout: 5000 },
    )
    const before = await host(path)
    await page.evaluate((code) => {
      window.live.close()
      window.refreshed = 0
      window.live = new WebSocket('ws://' + location.host + '/api/live/' + code)
      window.live.onmessage = () => window.refreshed++
    }, code)
    await page.waitForFunction(() => window.refreshed > 0, null, { timeout: 5000 })
    const restored = await host(path)
    assert.deepEqual(restored.players, before.players)
    assert.equal(restored.turn, before.turn)
    assert.equal(restored.title, before.title)
    assert.deepEqual(restored.options, before.options)
    assert.ok(restored.remaining <= before.remaining)
    await Promise.all([
      guest(path, { turn: 0, choices: [1] }),
      host(path, { turn: 0, choices: [0] }),
    ])
    const scores = (await guest(path)).players
      .map((p) => p.score)
      .sort((a, b) => a - b)
    assert.deepEqual(scores, [0, 100])
    await page.close()
  }
  await Promise.all(Array.from({ length: rooms }, playRoom))
  console.log(
    rooms,
    'rooms verified in ms including countdown',
    Math.round(performance.now() - started),
  )
  await host('auth/logout', {})
  await guest('auth/logout', {})
  await browser.close()
})()
  .then(() => process.exit(0))
  .catch((err) => {
    console.log(err.message)
    process.exit(1)
  })
