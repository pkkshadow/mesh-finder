"""Run from the project root with Python Playwright and Chrome installed."""
from pathlib import Path
from playwright.sync_api import sync_playwright

with sync_playwright() as playwright:
    browser = playwright.chromium.launch(channel="chrome", headless=True)
    page = browser.new_page(viewport={"width": 950, "height": 1080})
    errors = []
    page.on("pageerror", lambda exc: errors.append(str(exc)))
    page.goto(Path("preview/index.html").resolve().as_uri())
    panel = page.locator("#panel")
    assert "MESH FINDER" in panel.inner_text()
    assert "Unverified nodes" in page.locator("body").inner_text()
    assert "HILL" not in page.locator("#list").inner_text()
    page.screenshot(path=".pio/preview.png", full_page=True)
    page.click("#privacy")
    page.click("#tap")
    assert "HILL" in panel.inner_text() and "1.30 mi" in panel.inner_text()
    assert "UNVERIFIED NODES" in panel.inner_text()
    page.click("#fix")
    assert "Waiting for GPS" in panel.inner_text()
    page.click("#tap")
    assert "LongFast Text" in panel.inner_text() and "No position" in panel.inner_text()
    assert "OAK" in panel.inner_text() and "Waiting for GPS" not in panel.inner_text()
    page.click("#hold")
    page.click("#tap")
    page.click("#hold")
    assert "PHONE DASHBOARD" in panel.inner_text()
    page.click("#hold")
    assert "WiFi off" in panel.inner_text()
    page.click("#tap")
    page.click("#home")
    assert "MESH FINDER" in panel.inner_text()
    page.set_viewport_size({"width": 360, "height": 780})
    assert page.evaluate("document.body.scrollWidth<=innerWidth")
    html = Path("include/WebPage.h").read_text(encoding="utf8").split('R"MFWEB(')[1].split(')MFWEB"')[0]
    assert "SAMPLEONLY" not in html
    page.route("http://192.168.4.1/", lambda r:r.fulfill(content_type="text/html", body=html))
    page.route("http://192.168.4.1/api", lambda r:r.fulfill(json={
        "nodes":[], "history":[0]*15, "preset":"Offline", "mode":"Cycle",
        "gps":"No data","mv":0,"frames":0,"sats":-1,"positions":0,"masked":True,"uptime":3}))
    page.goto("http://192.168.4.1/")
    page.wait_for_selector("#state:has-text('Live')",timeout=5000)
    assert "Waiting" in page.locator("#details").inner_text()
    assert not errors,errors
    browser.close()
print("Desktop and mobile preview and embedded dashboard passed")
