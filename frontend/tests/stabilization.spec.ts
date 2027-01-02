import {test,expect} from '@playwright/test'
test('Save an edited generation to an owned bank only after approval',async({page})=>{
  await page.route('**/api/learning',route=>route.fulfill({json:{practice:[],history:[],progress:[]}}))
  await page.route('**/api/ai',route=>route.fulfill({json:[{
    id:5,status:'DONE',tokens:42,task:'QUESTIONS',result:{
      questions:[{prompt:'One half',choices:['50%','25%'],answers:[0]}]
    }
  }]}))
  await page.route('**/api/content?kind=BANK*',route=>route.fulfill({json:[
    {id:1,title:'My bank',editable:true},{id:2,title:'Other bank',editable:false}
  ]}))
  await page.route('**/api/content',route=>route.fulfill({status:204}))
  await page.goto('/learn')
  await page.getByText('One half',{exact:true}).first().click()
  await expect(page.getByRole('option',{name:'Other bank'})).toHaveCount(0)
  await page.locator('select[name=bank]').selectOption('1')
  await page.locator('textarea[name=title]').fill('One half as a percentage?')
  const submitted=page.waitForRequest('**/api/content')
  await page.getByRole('button',{name:'Approve as private draft'}).click()
  expect((await submitted).postDataJSON()).toMatchObject({
    parentId:1,published:false,visibility:'PRIVATE',title:'One half as a percentage?',
    data:{options:['50%','25%'],answers:[0],aiGenerated:true}
  })
})

const code='11111111-1111-1111-1111-111111111111'
test.beforeEach(async({page})=>{
  await page.route('**/api/games/counts?*',route=>route.fulfill({json:{200:4,102:0,103:0}}))
  await page.route('**/api/games/pool?*',route=>route.fulfill({json:{available:10}}))
  await page.route('**/api/dashboard',route=>route.fulfill({json:{
    user:{displayName:'Player',level:1,xp:0,rating:1000},
    platform:{onlineUsers:1,activeMatches:0},ownedTopics:[],games:['RANKED','CLASSIC'].map(id=>({id,nameEn:id,availability:'AVAILABLE'}))
  }}))
  await page.context().addCookies([{name:'locale',value:'en',url:'http://localhost'}])
  await page.route('**/api/auth/csrf',route=>route.fulfill({json:{token:'test'}}))
})

test('Watch a room, reload and recover the read-only score view',async({page})=>{
  await page.route('**/api/games/history',route=>route.fulfill({json:[]}))
  await page.route('**/api/games/'+code+'/watch',route=>route.fulfill({status:204}))
  await page.route('**/api/games/'+code,route=>route.fulfill({json:{
    mode:'FRIENDLY',spectator:true,turn:0,total:3,countdown:0,remaining:14,
    players:[{player:1,score:100,finished:false}],finished:false,
    options:['secret'],title:'Confidential',host:true
  }}))
  await page.goto('/play?room='+code)
  await page.getByRole('button',{name:/Watch/}).click()
  await expect(page.getByText('Watching live')).toBeVisible()
  await page.reload()
  await expect(page.getByText('100 points')).toBeVisible()
  await expect(page.getByText('Confidential')).toHaveCount(0)
  await expect(page.getByRole('button',{name:/Lock answer|Cancel game|Ready|Start match|Rematch/})).toHaveCount(0)
  await page.getByRole('button',{name:'Back to games'}).click()
  await page.reload()
  await page.getByRole('button',{name:/Join room/}).click()
  await expect(page.getByRole('button',{name:/Watch/})).toBeVisible()
})

test('Ranked request excludes creator IDs and resumes a timed question',async({page})=>{
  await page.route('**/api/games/history',route=>route.fulfill({json:[]}))
  await page.route('**/api/games',route=>route.fulfill({json:code}))
  await page.route('**/api/games/'+code,route=>route.fulfill({json:{
    mode:'RANKED',players:[{player:1,score:100}],turn:1,total:5,countdown:0,remaining:12,
    title:'Private prompt',options:['First','Second']
  }}))
  await page.goto('/play')
  await page.locator('[data-game=RANKED]').click()
  await page.locator('#setup .go').click()
  await page.locator('[data-source=GENERAL]').click()
  await page.locator('#setup .go').click()
  const sent=page.waitForRequest('**/api/games')
  await page.getByRole('button',{name:'Find opponent'}).click()
  expect((await sent).postDataJSON()).toMatchObject({questions:[],mode:'RANKED',seconds:20})
  await expect(page.getByText('Private prompt')).toBeVisible()
  await page.reload()
  await expect(page.getByText('12 seconds')).toBeVisible()
  await expect(page.getByText('2 / 5')).toBeVisible()
  await expect(page.getByText('100 points')).toBeVisible()
})

test('Guardian saves separate multiplayer and group permissions',async({page})=>{
  const child={id:9,name:'Mona',groupsAllowed:false,multiplayerAllowed:false}
  await page.route('**/api/circles/children',route=>route.fulfill({json:[child]}))
  await page.route('**/api/circles/children/9',route=>route.fulfill({status:204}))
  await page.goto('/community#family')
  await page.getByLabel('Allow multiplayer games').check()
  const sent=page.waitForRequest('**/api/circles/children/9')
  await page.getByRole('button',{name:'Save permissions'}).click()
  expect((await sent).postDataJSON()).toEqual({multiplayerAllowed:true,groupsAllowed:false})
})

test('Curriculum setup uses the selected subject and blocks empty sections',async({page})=>{
  await page.route('**/api/games/history',route=>route.fulfill({json:[]}))
  await page.route('**/api/curriculum/grades?*',route=>route.fulfill({json:[
    {id:102,nameEn:'Primary 1',nameAr:'أولى ابتدائي',playableCount:0,hasChildren:true}
  ]}))
  await page.route('**/api/curriculum/children?parentId=102&*',route=>route.fulfill({json:[
    {id:103,nameEn:'Term 1',nameAr:'الترم الأول',playableCount:0,hasChildren:true}
  ]}))
  await page.route('**/api/curriculum/children?parentId=103&*',route=>route.fulfill({json:[
    {id:200,nameEn:'Math',nameAr:'رياضيات',playableCount:4,hasChildren:true}
  ]}))
  await page.route('**/api/curriculum/children?parentId=200&*',route=>route.fulfill({json:[]}))
  await page.route('**/api/games',route=>route.fulfill({json:code}))
  await page.route('**/api/games/'+code,route=>route.fulfill({json:{
    mode:'CLASSIC',players:[],turn:0,total:4,countdown:1,remaining:30,finished:false
  }}))
  await page.goto('/play')
  await page.locator('[data-game=CLASSIC]').click()
  await page.locator('#setup .go').click()
  await page.locator('[data-source=CURRICULUM]').click()
  await page.getByRole('button',{name:/Primary 1/}).click()
  await expect(page.locator('.go')).toBeDisabled()
  await page.getByRole('button',{name:/Term 1/}).click()
  await page.getByRole('button',{name:/Math/}).click()
  await page.locator('.go').click()
  await page.goBack()
  await expect(page.getByText(/Primary 1.*Term 1.*Math/)).toBeVisible()
  await page.locator('.go').click()
  const sent=page.waitForRequest('**/api/games')
  await page.locator('#setup button[type=submit]').click()
  expect((await sent).postDataJSON()).toMatchObject({sourceId:200,questions:[],mode:'CLASSIC'})
})

for(const locale of ['en','ar']){
  test('Presence clears stale activity and recovers on visibility '+locale,async({page})=>{
    await page.context().addCookies([{name:'locale',value:locale,url:'http://localhost'}])
    await page.route('**/api/games/history',route=>route.fulfill({json:[]}))
    await page.route('**/api/presence/heartbeat',route=>route.fulfill({status:204}))
    await page.route('**/api/auth/csrf',route=>route.fulfill({json:{token:'test'}}))
    let failed=true
    await page.route('**/api/presence/summary',route=>failed ? route.fulfill({status:503}) :
      route.fulfill({json:{onlineUsers:7,activeMatches:3}}))
    await page.goto('/play')
    const activity=page.locator('.online')
    await expect(activity).toContainText(locale==='en'?'1 online':'1 متصل')
    const restore=()=>page.evaluate(()=>{document.dispatchEvent(new Event('visibilitychange'))})
    await restore()
    await expect(activity).toHaveText(locale==='en'?'Activity unavailable':'النشاط مش متاح دلوقتي')
    failed=false
    await restore()
    await expect(activity).toContainText(locale==='en'?'7 online · 3 live matches':'7 متصل · 3 مباراة شغالة')
  })
}

test('Private topic selection retains filters and respects the pool size',async({page})=>{
  await page.route('**/api/games/history',route=>route.fulfill({json:[]}))
  await page.route('**/api/topics?*',route=>route.fulfill({json:[{id:73,title:'My study pack'}]}))
  await page.route('**/api/games/pool?*',route=>route.fulfill({json:{available:route.request().url().includes('HARD')?1:4}}))
  await page.goto('/play?game=CLASSIC')
  await page.locator('.go').click()
  await page.locator('[data-source=MINE]').click()
  await page.getByText('My study pack').click()
  await page.locator('.go').click()
  await page.locator('input[type=number]').first().fill('3')
  await page.locator('summary').click()
  await page.locator('#setup select').first().selectOption('HARD')
  await expect(page.locator('.go')).toBeDisabled()
  await page.locator('input[type=number]').first().fill('1')
  await expect(page.locator('.go')).toBeEnabled()
})

test('All fifteen covers lead to mode-specific settings on mobile',async({page})=>{
  const modes=['CLASSIC','RANKED','FRIENDLY','BOT','SPEED','SURVIVAL','TEAM','ROYALE','ROOM','DAILY','TOURNAMENT','ADVENTURE','CARDS','EXAM','ASYNC']
  await page.setViewportSize({width:390,height:850})
  await page.route('**/api/dashboard',route=>route.fulfill({json:{
    user:{displayName:'Player',xp:0,rating:1000},ownedTopics:[],resumableSessions:[],
    games:modes.map(id=>({id,nameEn:id,availability:'AVAILABLE'}))
  }}))
  await page.route('**/api/games/history',route=>route.fulfill({json:[]}))
  await page.goto('/play')
  for(const mode of modes){
    if(mode==='DAILY') await page.locator('.quick button').first().click()
    else await page.locator('[data-game='+mode+']').click()
    await expect(page).toHaveURL(/game=/)
    await expect(page.locator('#setup .art img')).toHaveAttribute('src',new RegExp(mode==='ROYALE'?'royale':mode))
    await page.locator('#setup .go').click()
    if(mode!=='DAILY'){
      const restricted=['RANKED','FRIENDLY','ROOM','TEAM','ASYNC','TOURNAMENT','ROYALE'].includes(mode)
      await expect(page.locator('[data-source=MINE]')).toHaveCount(restricted?0:1)
      await page.locator('[data-source=GENERAL]').click()
    }
    await page.locator('#setup .go').click()
    await expect(page.locator('[type=submit]')).toBeEnabled()
    await expect(page.locator('#setup select')).toHaveCount(['RANKED','DAILY'].includes(mode)?0:mode==='BOT'?3:2)
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy()
    await page.getByRole('link',{name:/Gaweb/}).click()
    await expect(page.locator('.quick')).toBeVisible()
  }
})
