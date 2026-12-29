// In an embedded Studio, let the same-origin site start the download. WebKit
// otherwise treats a blob link in the child as an attempt to navigate the frame.
export function download(file,name){
  let doc=document
  if(parent!==window&&new URLSearchParams(location.search).get('embed')==='1'){
    try {doc=parent.document} catch { /* Third-party embedding cannot access its parent. */ }
  }
  const link=doc.createElement('a')
  const url=URL.createObjectURL(file)
  link.href=url
  link.download=name
  doc.body.append(link)
  link.click()
  link.remove()
  setTimeout(()=>URL.revokeObjectURL(url),3000)
}
