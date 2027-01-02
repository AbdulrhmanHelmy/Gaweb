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
  const exam=await host('games?untimed=true',{mode:'EXAM',seconds:60,questions:[4,5]})
  const attempt='games/'+exam
  await assert.rejects(guest(attempt))
  await host(attempt,{turn:1,choices:[0],marked:true})
  await host(attempt,{turn:1,choices:[1],marked:false})
  await host(attempt,{turn:0,choices:[1]})
  await host(attempt,{turn:0,choices:[],marked:true})
  const saved=await host(attempt)
  assert.equal(saved.answered,1)
  assert.equal(saved.questions[0].marked,true)
  assert.equal(saved.questions[1].marked,false)
  assert.equal(saved.questions[1].correct,undefined)
  assert.equal(saved.questions[1].solutions,undefined)
  assert.equal(saved.questions[1].explanation,undefined)
  const [result,duplicate]=await Promise.all([host(attempt+'/submit',{}),host(attempt+'/submit',{})])
  assert.deepEqual(result,duplicate)
  assert.equal(result.unanswered,1)
  assert.equal(result.review.length,2)
  await assert.rejects(host(attempt,{turn:0,choices:[1]}))
  assert.deepEqual(await host(attempt),result)
  const timed='games/'+await host('games',{mode:'EXAM',seconds:5,questions:[4]})
  await host(timed,{turn:0,choices:[1]})
  await new Promise(resolve=>setTimeout(resolve,9100))
  const expired=await host(timed)
  assert.equal(expired.finished,true)
  assert.equal(expired.myScore,100)
  assert.equal(expired.duration,5)
  await assert.rejects(host(timed,{turn:0,choices:[]}))
  const route={mode:'ADVENTURE',seconds:60,questions:[],sourceId:3,count:2}
  const run='games/'+await guest('games',route)
  await assert.rejects(host(run))
  await assert.rejects(guest(run+'/stage',{index:1}))
  await guest(run+'/stage',{index:0})
  await new Promise(resolve=>setTimeout(resolve,3300))
  const firstStage=await guest(run)
  const known=saved.questions.findIndex(q=>q.title===firstStage.title)
  const answer=known===0?[1]:known===1?[0]:[0,2]
  await guest(run,{turn:0,choices:answer})
  const retry='games/'+await guest('games',route)
  const stages=await guest(retry)
  assert.equal(stages.routeId,firstStage.routeId)
  assert.equal(stages.checkpoint,1)
  await guest(retry+'/stage',{index:0})
  await new Promise(resolve=>setTimeout(resolve,3300))
  assert.equal((await guest(retry)).title,firstStage.title)
  await guest(retry,{turn:0,choices:[]})
  const continued='games/'+await guest('games',route)
  await guest(continued+'/stage',{index:1})
  await new Promise(resolve=>setTimeout(resolve,3300))
  assert.equal((await guest(continued)).turn,1)
  console.log('Exam and Adventure journeys passed')
  if (process.env.GAWEB_TEST_CURRICULUM === '1') {
    const page = await ctx.newPage()
    page.setDefaultTimeout(10000)
    await page.goto('http://localhost:3000/play')
    await page.locator('[data-game=RANKED]').click()
    await page.locator('#setup .go').click()
    await page.locator('[data-source=CURRICULUM]').click()
    const configure = page.locator('#setup .go')
    for (const [depth,count] of [10,10,10,9,9].entries()) {
      const row = page.locator('#setup .choices button').filter({hasText:new RegExp('\\b'+count+' questions')}).first()
      await row.click()
      await page.locator('#setup [aria-live]').filter({hasText:count+' playable'}).waitFor()
      assert.equal(await configure.isEnabled(),depth===2)
    }
    assert.equal((await host('games/pool?mode=RANKED&sourceId=9007199254740991')).available,0)
    await assert.rejects(host('games',{mode:'RANKED',seconds:20,questions:[],sourceId:203}))
    await assert.rejects(host('games',{mode:'RANKED',seconds:20,questions:[],sourceId:9007199254740991}))
    await page.goto('http://localhost:3000/play')
    await page.locator('[data-game=RANKED]').click()
    await configure.click()
    await page.locator('[data-source=GENERAL]').click()
    await configure.click()
    await page.locator('#setup [aria-live]').filter({hasText:'10 playable'}).waitFor()
    await page.close()
  }
  if (process.env.SETUP_SHOTS) {
    const page = await ctx.newPage()
    page.setDefaultTimeout(8000)
    for (const locale of ['ar', 'en']) {
      await ctx.addCookies([{ name: 'locale', value: locale, url: 'http://localhost:3000' }])
      for (const width of [390, 1440]) {
        await page.setViewportSize({ width, height: width === 390 ? 850 : 960 })
        for (const mode of ['CLASSIC', 'FRIENDLY', 'RANKED']) {
          await page.goto('http://localhost:3000/play')
          await page.locator('[data-game=' + mode + ']').click()
          const capture = async (step) => {
            await page.locator('#setup .stage').waitFor()
            await page.evaluate(() => document.fonts.ready)
            await page.waitForTimeout(320)
            assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'setup overflow '+mode+' '+locale+' '+width+' '+step)
            await page.screenshot({fullPage:true,path:process.env.SETUP_SHOTS+'/'+mode+'-'+locale+width+'-'+step+'.png'})
          }
          await capture('details')
          await page.locator('#setup .go').click()
          await capture('content')
          await page.locator('[data-source=GENERAL]').click()
          await page.locator('#setup .go').click()
          await page.locator('#setup [aria-live]').filter({hasText:/[0-9]/}).waitFor()
          await capture('settings')
          if (width === 390 && locale === 'en' && mode !== 'RANKED') {
            const created = page.waitForResponse(r => r.url().endsWith('/api/games') && r.request().method() === 'POST')
            await page.locator('#setup .go').click()
            const response=await created
            assert.ok(response.ok(), 'setup failed '+response.status())
            await page.waitForSelector('#setup',{state:'detached'})
            await page.evaluate(()=>sessionStorage.removeItem('activeRoom'))
          }
        }
      }
    }
    await page.close()
    console.log('36 real setup views and two created games')
  }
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
  async function connect(context, code) {
    const page = await context.newPage()
    await page.goto('http://localhost:3000/account')
    await page.evaluate(code => {
      window.roomSocket = new WebSocket('ws://' + location.host + '/api/live/' + code)
      window.roomSocket.onmessage = event => {
        if (event.data === 'ready') window.authorized = true
        if (event.data === 'refresh') window.changed = true
      }
    }, code)
    await page.waitForFunction(() => window.authorized, null, { timeout: 5000 })
    return page
  }

  async function reconnectBoth(code) {
    const path = 'games/' + code
    const clients = [host, guest]
    const contexts = [ctx, other]
    const before = await Promise.all(clients.map(call => call(path)))
    assert.equal(before[0].title, before[1].title)
    assert.ok(before[0].title)
    const sockets = await Promise.all(contexts.map(context => connect(context, code)))
    // Destroy both client transports and all their in-page state. Retain only authenticated cookies.
    await Promise.all(sockets.map(page => page.close()))
    const fresh = await Promise.all(contexts.map(context => connect(context, code)))
    const after = await Promise.all(clients.map(call => call(path)))
    for (const [i, state] of after.entries()) {
      const old = before[i]
      assert.deepEqual(state.players, old.players)
      assert.equal(state.players.length, 2)
      assert.equal(state.turn, old.turn)
      assert.equal(state.title, old.title)
      assert.deepEqual(state.options, old.options)
      assert.ok(state.remaining <= old.remaining && state.remaining > 0)
      assert.ok(!('answers' in state))
    }
    return fresh
  }

  async function verifyRefresh(pages) {
    await Promise.all(pages.map(page => page.waitForFunction(() => window.changed, null, { timeout: 5000 })))
    await Promise.all(pages.map(page => page.close()))
  }

  if (process.env.GAWEB_TEST_RECOVERY === '1') {
    const thirdContext = await browser.newContext({baseURL:'http://localhost:3000/api/'})
    const third = await setup(thirdContext)
    const royale = await host('games', {mode:'ROYALE',seconds:10,questions:[4,4]})
    const route = 'games/' + royale
    const invite = (await host(route)).invite
    const trio = [host,guest,third]
    for (const client of [guest,third]) await client('games/invite/' + invite + '/join', {})
    await Promise.all(trio.map(client => client(route + '/ready', {})))
    await host(route + '/start', {})
    await new Promise(resolve => setTimeout(resolve,3400))
    await Promise.all(trio.map(client => client(route,{turn:0,choices:[1]})))
    await thirdContext.close()
    await Promise.all([host(route,{turn:1,choices:[1]}),guest(route,{turn:1,choices:[0]})])
    await new Promise(resolve => setTimeout(resolve,25000))
    const settled = await host(route)
    assert.equal(settled.outcome,'WON')
    assert.equal(settled.players.filter(p => p.eliminated_round===2).length,2)
    console.log('Three authenticated Royale players, simultaneous answers and disconnected deadline verified')
    const modes = ['FRIENDLY', 'TEAM', 'ROYALE', 'ROOM', 'TOURNAMENT', 'ASYNC']
    for (const mode of modes) {
      const code = await host('games', { mode, seconds: 60, questions: mode === "TOURNAMENT" ? [4,4,4,4] : [4] })
      const path = 'games/' + code
      const token = (await host(path)).invite
      assert.match(token, /^[A-F0-9]{12}$/)
      assert.equal(await guest('games/invite/' + token + '/join', {}), code)
      if (mode !== 'ASYNC') {
        await Promise.all([host(path + '/ready', {}), guest(path + '/ready', {})])
        await host(path + '/start', {})
      }
      await new Promise(resolve => setTimeout(resolve, 3400))
      const pages = await reconnectBoth(code)
      const move = { turn: 0, choices: [1] }
      await host(path, move)
      await guest(path, { turn: 0, choices: [0] })
      if (mode === 'TOURNAMENT') {
        for (let turn = 1; turn < 3; turn++) {
          await new Promise(resolve => setTimeout(resolve, 3400))
          await Promise.all([host(path, {turn, choices:[1]}), guest(path, {turn, choices:[0]})])
        }
      }
      await verifyRefresh(pages)
      await assert.rejects(host(path, move), /Failed games/)
      const results = await Promise.all([host(path), guest(path)])
      for (const result of results) {
        assert.equal(result.finished, true)
        assert.deepEqual(result.players.map(p => p.score).sort((a,b) => a-b), [0,mode === "TOURNAMENT" ? 300 : 100])
      }
      console.log(mode, 'both recovered, replay rejected, settlement verified')
    }
  }
  if (process.env.GAWEB_TEST_RANKED === '1') {
    // Disposable fixture only. Ten isolated prompts with option zero correct.
    const rules = { mode: 'RANKED', seconds: 20, questions: [] }
    const [code, otherCode] = await Promise.all([host('games', rules), guest('games', rules)])
    assert.equal(otherCode, code)
    const path = 'games/' + code
    assert.equal((await guest(path)).players.length, 2)
    await new Promise(resolve => setTimeout(resolve, 3400))
    const pages = await reconnectBoth(code)
    for (let turn = 0; turn < 10; turn++) {
      const [left, right] = await Promise.all([host(path), guest(path)])
      assert.equal(left.title, right.title)
      assert.ok(left.title && !('answers' in left))
      const responses = await Promise.all([
        host(path, { turn, choices: [0] }),
        guest(path, { turn, choices: [1] }),
      ])
      assert.ok(responses.every(response => !('correct' in response)))
    }
    await verifyRefresh(pages)
    await assert.rejects(host(path, { turn: 9, choices: [0] }), /Failed games/)
    const [winner, loser] = await Promise.all([host(path), guest(path)])
    assert.ok(winner.finished && loser.finished)
    assert.deepEqual([winner.myScore, loser.myScore], [1000, 0])
    const ratings = await Promise.all([host('rewards'), guest('rewards')])
    assert.deepEqual(ratings.map(row => row.rating), [1016, 984])
    console.log('Ranked verified', winner.myScore, loser.myScore, ratings.map(row => row.rating))
  }
  await host('auth/logout', {})
  await guest('auth/logout', {})
  await browser.close()
})()
  .then(() => process.exit(0))
  .catch((err) => {
    console.log(err.message)
    process.exit(1)
  })
