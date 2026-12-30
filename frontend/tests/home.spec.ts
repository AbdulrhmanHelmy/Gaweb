import { test,expect } from '@playwright/test'

for(const width of [390,1440]){
  test('Locale navigation at '+width,async ({page})=>{
    await page.setViewportSize({width,height:900})
    await page.goto('/')
    for(const [lang,dir,label] of [['ar-EG','rtl','English'],['en','ltr','العربية']]){
      await expect(page.locator('html')).toHaveAttribute('lang',lang)
      await expect(page.locator('html')).toHaveAttribute('dir',dir)
      await page.getByRole('link').click()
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
