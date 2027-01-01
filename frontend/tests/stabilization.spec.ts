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
  await page.locator('#setup select').first().selectOption('CURRICULUM')
  const next=page.getByRole('combobox',{name:'Next level'})
  await next.selectOption('102')
  await expect(page.locator('select[name=sourceId]')).toHaveValue('')
  expect(await page.locator('select[name=sourceId]').evaluate(el=>(el as HTMLSelectElement).validity.valueMissing)).toBe(true)
  await next.selectOption('103')
  await next.selectOption('200')
  await expect(page.locator('[name=sourceId]')).toHaveValue('200')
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
