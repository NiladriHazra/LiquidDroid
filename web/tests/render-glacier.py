"""Bake the Mobile gallery's own Ribbon fragment shader for software browsers.

Run from web/ with Python Playwright, WebGPU Chrome and cwebp. The resulting
static texture lets the CPU path and the GPU lens sample identical colors.
"""
import base64
from pathlib import Path
import subprocess

from playwright.sync_api import sync_playwright

fragment = Path("../library/glass/src/gallery/ribbon.wgsl").read_text()
# FilmNative uses light appearance, sky 1 and shift 0. The target is
# rgba8unorm (encoded values), so no sRGB transfer function is needed.
source = """
struct RuneShaderIn { @builtin(position) pos: vec4f, @location(0) uv: vec2f };
struct Params { params: array<vec4f, 1> };
const u_rune = Params(array<vec4f, 1>(vec4f(0., 1., 420./910., 0.)));
fn rune_from_srgb(color: vec4f) -> vec4f { return color; }
@vertex fn vs_main(@builtin(vertex_index) i: u32) -> RuneShaderIn {
    let uv = array<vec2f, 3>(vec2f(0., 0.), vec2f(2., 0.), vec2f(0., 2.))[i];
    return RuneShaderIn(vec4f(uv * vec2f(2., -2.) + vec2f(-1., 1.), 0., 1.), uv);
}
""" + fragment

with sync_playwright() as pw:
    browser = pw.chromium.launch(channel="chrome")
    page = browser.new_page()
    page.route("http://127.0.0.1/**", lambda req: req.fulfill(
        content_type="text/html", body='<canvas width="1008" height="2184"></canvas>'))
    page.goto("http://127.0.0.1/")
    url = page.evaluate("""async code => {
      const adapter = await navigator.gpu?.requestAdapter()
      if (!adapter) throw Error("Rendering Glacier requires WebGPU")
      const device = await adapter.requestDevice()
      const canvas = document.querySelector("canvas")
      const target = canvas.getContext("webgpu")
      const format = "rgba8unorm"
      target.configure({device,format,alphaMode:"opaque"})
      const module = device.createShaderModule({code})
      const pipeline = await device.createRenderPipelineAsync({
        layout:"auto",vertex:{module,entryPoint:"vs_main"},
        fragment:{module,entryPoint:"fs_main",targets:[{format}]}
      })
      const encoder = device.createCommandEncoder()
      const pass = encoder.beginRenderPass({colorAttachments:[{
        view:target.getCurrentTexture().createView(),loadOp:"clear",storeOp:"store",
        clearValue:{r:0,g:0,b:0,a:1}
      }]})
      pass.setPipeline(pipeline)
      pass.draw(3)
      pass.end()
      device.queue.submit([encoder.finish()])
      const result = canvas.toDataURL()
      device.destroy()
      return result
    }""", source)
    browser.close()
subprocess.run(["cwebp", "-quiet", "-q", "94", "-m", "6", "-o", "static/glacier.webp", "--", "-"],
               input=base64.b64decode(url.split(",")[1]), check=True)
