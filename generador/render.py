import asyncio, sys
from playwright.async_api import async_playwright

async def _render(jobs):
    async with async_playwright() as p:
        b = await p.chromium.launch(executable_path="/opt/pw-browsers/chromium-1194/chrome-linux/chrome",
                                    args=["--disable-gpu", "--font-render-hinting=none"])
        for html, png, w, h, dsf in jobs:
            ctx = await b.new_context(viewport={"width": w, "height": h}, device_scale_factor=dsf)
            pg = await ctx.new_page()
            await pg.goto("file://" + html)
            await pg.evaluate("document.fonts.ready")
            await pg.wait_for_timeout(250)
            await pg.screenshot(path=png, full_page=False)
            await ctx.close()
        await b.close()

def render(jobs):
    asyncio.run(_render(jobs))

if __name__ == "__main__":
    html, png = sys.argv[1], sys.argv[2]
    w = int(sys.argv[3]) if len(sys.argv) > 3 else 412
    h = int(sys.argv[4]) if len(sys.argv) > 4 else 920
    dsf = float(sys.argv[5]) if len(sys.argv) > 5 else 1080/412
    render([(html, png, w, h, dsf)])
