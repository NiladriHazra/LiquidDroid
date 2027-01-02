// Each Web control has its own permalink, native DOM, copied examples and
// benchmark. Nothing here changes the corresponding Android/Rune catalog.
const entries=[
  ['surface','plain','Glass Surface','Type to replace the text inside the glass.','custom text children refraction frost wrapper'],
  ['tabs','tabs','Glass tab bar','Hold a tab and slide across the bar. Release to select.','lens search navigation home listen saved profile'],
  ['volume','slider','Glass volume','Drag the lens or use the arrow keys to change the volume.','slider drag lens'],
  ['switch','switch','Glass switch','Tap to toggle the switch or drag the lens across the track.','toggle lens on off'],
  ['follow','follow','Follow button','Press the button to follow or unfollow.','pressed following'],
  ['like','heart','Like button','Press the heart to like or unlike.','icon favorite heart'],
  ['play','transport','Play button','Play or pause a slideshow of the gallery wallpapers.','media transport pause'],
  ['bookmark','bookmark','Bookmark button','Press to save or remove a bookmark.','icon save saved'],
  ['shuffle','shuffle','Shuffle button','Turn shuffle on or off.','icon random'],
  ['next','next','Next button','Advance to the next wallpaper.','primary next photo'],
  ['previous','prev','Previous button','Return to the previous wallpaper.','back'],
  ['logo','shape','Glass logo','See how light bends around the LiquidDroid mark.','shape svg image'],
  ['wallpaper','wallpaper','Wallpaper picker','Use the arrows to change the wallpaper behind the glass.','background switcher'],
]
export const surfaceItems=entries.map(([key,scene,name,description,terms])=>({
  id:'glass-'+key,name,scene,description,keywords:['dom','html',...terms.split(' ')],
  group:'Web',react:'GlassSurface',symbols:[],
}))
export const surfaceItem=surfaceItems[0]
export const sceneItem=scene=>surfaceItems.find(item=>item.scene===scene)
