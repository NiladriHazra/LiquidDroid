import {collection,category,categories,searchTerms} from './collection.js'
import {glyph} from './glyphs.js'
import {previews} from './preview-motion.js'

import {chapters as tour,screenFor,screens} from './tour-list.js'

const galleryModes=['home','tour','components','about']
export const isPage=id=>galleryModes.includes(id)||id==='benchmarks'
const pageNames={home:'LiquidDroid for Web',components:'Components',tour:'App tour',about:'About',benchmarks:'Benchmarks'}
const chapters=tour.map(([title,short,rows])=>({
  title,short,items:rows.map(([id])=>screenFor(id)),
}))

function shot(item){
  return `<span class="web-sample" data-sample="${item.id}"${item.control?' data-tour':''}>
    <img draggable="false" loading="lazy" width="672" height="1456"
      alt="" src="./${item.control?'tour-':''}posters/${item.id}.webp?v=__MEDIA_VERSION__"></span>`
}

function card(item){
  return `<a class="web-card" data-id="${item.id}" href="${item.control?'./demo.html':''}#/${item.id}">
    ${shot(item)}
    <span class="web-label"><strong>${item.name}</strong><span>${item.control?item.group:category(item.id)}</span></span>
  </a>`
}

function home(){
  return `<section class="web-intro" aria-label="Interactive glass tab bar">
    <div class="home-stage"></div>
    <h1>LiquidDroid <span>for Web</span></h1>
    <div class="home-actions">
      <a class="web-action" href="#/components">Browse ${collection.length} components</a>
      <a href="#/tour">App tour</a>
    </div>
    <a class="home-example" href="#/glass-tabs">Open tab bar <span aria-hidden="true">↗</span></a>
  </section>`
}

function chaptersMarkup(){
  return `<section class="web-collection chapters" aria-label="Web app tour">
    <div class="collection-heading">
      <h1>Inside the app</h1>
      <p>${screens.length} live examples</p>
      <button type="button" class="sample-toggle" data-motion></button>
    </div>
    <div class="category-bar" aria-label="Jump to chapter">
      ${chapters.map(({short},i)=>`<button data-jump="${i}">${short}</button>`).join('')}
    </div>
    ${chapters.map(({title,items},i)=>`<section data-chapter="${i}" tabindex="-1">
      <h2 class="${i===0?'sr-only':''}">${title}</h2><div class="web-grid">${items.map(card).join('')}</div>
    </section>`).join('')}
    <a class="web-action" href="#/components">All components</a>
  </section>`
}
function shelf(){
  return `<section class="web-collection shelf">
    <div class="collection-heading">
      <div><h1>Components</h1><p aria-live="polite" class="match-count"></p></div>
      <div class="gallery-tools">
        <button type="button" class="sample-toggle" data-motion></button>
        <label class="web-filter"><input type="search" placeholder="Filter" aria-label="Filter components" autocomplete="off"></label>
      </div>
    </div>
    <div class="category-bar" role="group" aria-label="Filter by category">
      ${['All',...categories].map(group=>`<button type="button" data-category="${group}">${group}</button>`).join('')}
    </div>
    <div class="web-grid"></div>
    <p class="empty-shelf" hidden>No matching components. <button>Show everything</button></p>
  </section>`
}

function about(){
  return `<article class="web-about">
    <img src="./mark.svg" alt="" width="76" height="76">
    <h1>LiquidDroid for Web</h1>
    <p>Try the 51 controls from the Android gallery and ${collection.length-51} Web examples. Rust and Rune draw the Android controls locally with WebAssembly.</p>
    <a class="web-action" href="#/components">Explore components</a>
    <a class="web-action secondary" download href="./liquiddroid-web.tgz">Download package</a>
    <h2>Use it in your app</h2>
    <p>Save the package in your project folder. Install it, then open a component and choose Code for a working React or JavaScript example.</p>
    <pre><code>npm install ./liquiddroid-web.tgz</code></pre>
    <h2>Glass for your own content</h2>
    <p><a href="#/glass-surface">Glass Surface</a> wraps HTML, including links and buttons. The lens samples a background image you choose. Photos you open here stay on this device.</p>
    <h2>Performance</h2>
    <p>WebGPU support varies by browser. The gallery can also draw in software. <a href="#/benchmarks">Run benchmarks</a> to measure a specific control on this device.</p>
    <a class="web-action secondary" href="https://github.com/NiladriHazra/LiquidDroid" target="_blank" rel="noopener">LiquidDroid on GitHub</a>
  </article>`
}

export function createGallery(root,navigate,embedded){
  const preference={}
  let group='All',query='',motion,page,scroll=0,from='components'
  function links(node){
    if(!embedded)return
    for(const anchor of node.querySelectorAll('a[href^="#/"],a[href^="./demo.html#/"]')){
      const id=anchor.hash.slice(2)
      const route=anchor.getAttribute('href').startsWith('#/')?id:'tour/'+id+'/live'
      anchor.href=new URL('#/web/'+route,parent.location.href).href
      anchor.target='_parent'
    }
  }
  function filters(){
    const field=root.querySelector('.web-filter input')
    field.before(glyph('search'))
    field.value=query
    const buttons=root.querySelectorAll('[data-category]')
    const grid=root.querySelector('.web-grid')
    const empty=root.querySelector('.empty-shelf')
    const count=root.querySelector('.match-count')
    const all=collection
    const terms=new Map(all.map(item=>[item,searchTerms(item)]))
    function draw(){
      for(const btn of buttons)btn.setAttribute('aria-pressed',String(group===btn.dataset.category))
      const phrase=query.toLowerCase().trim()
      const words=phrase.split(/\s+/)
      const exact=all.find(item=>item.name.toLowerCase()===phrase)
      const matches=all.filter(item=>{
        if(exact && item!==exact)return false
        if(group!=='All' && category(item.id)!==group)return false
        return words.every(word=>terms.get(item).includes(word))
      })
      const noun=phrase?'result':'component'
      count.textContent=matches.length+' '+noun+(matches.length===1?'':'s')
      grid.innerHTML=matches.map(card).join('')
      links(grid)
      motion?.refresh()
      empty.hidden=matches.length>0
    }
    for(const btn of buttons)btn.onclick=()=>{group=btn.dataset.category;draw()}
    empty.querySelector('button').onclick=()=>{group='All';field.value=query='';draw();field.focus()}
    field.oninput=()=>{query=field.value;draw()}
    field.onkeydown=e=>{if(e.key==='Enter')grid.querySelector('a')?.click()}
    draw()
  }
  function show(id){
    motion?.destroy()
    motion=undefined
    if(page){scroll=scrollY;from=page}
    const restore=!page&&id===from
    page=galleryModes.includes(id)?id:null
    root.hidden=!page
    if(!page){
      root.replaceChildren()
      return false
    }
    root.innerHTML=id==='about'?about():id==='components'?shelf():(id==='home'?home():'')+chaptersMarkup()
    links(root)
    if(id==='components')filters()
    if(id!=='about')motion=previews(root,preference)
    if(id==='tour'||id==='home'){
      for(const button of root.querySelectorAll('[data-jump]'))button.onclick=()=>{
        const chapter=root.querySelector('[data-chapter="'+button.dataset.jump+'"]')
        chapter.focus({preventScroll:true})
        chapter.scrollIntoView({behavior:matchMedia('(prefers-reduced-motion: reduce)').matches?'instant':'smooth'})
      }
    }
    document.title=id==='home'?pageNames.home:pageNames[id]+' · LiquidDroid for Web'
    root.focus({preventScroll:true})
    window.scrollTo({top:restore?scroll:0,behavior:'instant'})
    return true
  }
  return {show,back:()=>navigate('#/'+from)}
}
