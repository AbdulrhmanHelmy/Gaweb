import { test,expect } from '@playwright/test'

for(const width of [390,1440]){
  test('Locale navigation at '+width,async ({page})=>{
    await page.setViewportSize({width,height:900})
    await page.goto('/')
    for(const [lang,dir,label] of [['ar-EG','rtl','English'],['en','ltr','العربية']]){
      await expect(page.locator('html')).toHaveAttribute('lang',lang)
      await expect(page.locator('html')).toHaveAttribute('dir',dir)
      await page.locator('a[href="#discover"]').click()
      await expect(page).toHaveURL(/#discover$/)
      expect(await page.evaluate(()=>document.documentElement.scrollWidth)).toBe(width)
      await page.evaluate(()=>window.scrollTo(0,0))
      await page.screenshot({path:'../docs/design/'+lang+width+'.png',fullPage:true})
      await page.getByRole('button',{name:label}).click()
      await expect(page.locator('html')).not.toHaveAttribute('lang',lang)
      await page.reload()
    }
    await expect(page.locator('html')).toHaveAttribute('dir','rtl')
  })
}

test('Account and studio navigation',async({page})=>{
  await page.setViewportSize({width:390,height:844})
  await page.goto('/')
  await page.locator('a[href="/account"]').click()
  await page.getByRole('button',{name:'اعمل حساب',exact:true}).first().click()
  await page.getByRole('checkbox').check()
  await expect(page.locator('[name=guardianEmail]')).toHaveCount(0)
  await expect(page.locator('form button[type=submit]').first()).toBeDisabled()
  await page.getByRole('checkbox').uncheck()
  await expect(page.locator('form button[type=submit]').first()).toBeEnabled()
  await page.locator('a[href="/studio"]').click()
  await page.getByRole('button',{name:'+ سؤال',exact:true}).click()
  await expect(page.locator('[name=option]')).toHaveCount(2)
  await page.getByRole('button',{name:'زوّد اختيار'}).click()
  await expect(page.locator('[name=option]')).toHaveCount(3)
  expect(await page.evaluate(()=>document.documentElement.scrollWidth)).toBe(390)
})
