// The app tour and the component catalog have independent recordings.
// Each screen links to the particular control being demonstrated.
export const chapters=[
  ['Inside the app','Highlights',[
    ['materials','Materials','portable','Change the glass size, open the controls and compare two levels of frost.','pearl'],
    ['colors','Colors','color','Pick a swatch, then fine-tune the hue and opacity.'],
    ['date-time','Date & Time','date-time','Pick a day, scroll the time and switch to the compact field.'],
    ['timer','Timer','timer','Start a seven-minute timer, pause it and reset it.'],
  ]],
  ['Light and glass','Glass',[
    ['materials-day','Daylight','pane','Scroll to compare regular glass, clear glass and prominent buttons.','pearl'],
    ['materials-night','Night','app','Change the spacing between the glass actions and try the night palette.','ink'],
    ['light-shift','Adaptive glass','wallpaper-layer','Move the glass between light and dark areas. Watch the text change color.','split'],
    ['surfaces','Backdrops','wallpaper','Change the artwork beneath both glass panels.','lagoon'],
  ]],
  ['Getting around','Navigation',[
    ['catalog-list','Browse','list','Switch the component list between cards and rows.','dark'],
    ['tabs','Tab bar','glass-tabs','Drag the selection across the tabs or tap one to open a screen.'],
    ['find','Search','search','Search for glass and open a matching screen.','dark'],
    ['appearance','Appearance','theme','Change the theme and motion preferences.','dark'],
  ]],
  ['Touch and motion','Motion',[
    ['morph','Morphing','glass-shuffle','Split the actions apart, then slide them back together.'],
    ['lens','Refraction','glass-surface','Compare frosted and clear glass while moving the lens.','ink'],
    ['magnifier','Magnifier','host','Drag the magnifier over the artwork and edit its caption.'],
    ['buttons','Buttons','button','Use buttons of different sizes to add items, then reset the count.'],
  ]],
  ['Making a choice','Pickers',[
    ['spectrum','Spectrum','color','Change the hue and opacity or save a swatch.','dark'],
    ['hours','Time','time','Set the time with the wheels or a compact field.','dark'],
    ['duration','Countdown','countdown','Set hours and minutes, then start or pause the countdown.','dark'],
    ['months','Month & Year','month-year','Choose the month and year independently.','dark'],
  ]],
  ['Menus and messages','Menus',[
    ['menus','Menus','menu-item','Choose a recording action from the menu.'],
    ['layers','Popover & alert','alert','Open the confirmation and remove a photo from the sample album.'],
    ['reactions','Messages','message','Open the reactions and choose a response.','dark'],
    ['sessions','Planning','date','Change the date of the photo session.'],
  ]],
  ['Working with controls','Controls',[
    ['mix-console','Audio controls','volume-slider','Change the room, reverb and playback volume.'],
    ['photos','Lists','swipe','Swipe an item to reveal its actions, then undo the change.'],
    ['sound','Navigation','segments','Switch tabs and filter the library.'],
    ['indicators','Progress','progress','Start or pause a download and preview the empty states.'],
  ]],
  ['More from the gallery','Gallery',[
    ['index','Component index','search','Filter the component grid and open a demo.'],
    ['mixer','Mixer','switch','Change the room and switch spatial audio on or off.'],
    ['calendar','Calendar','calendar','Move from month to month and choose a date.'],
    ['controls','Controls','segments','Adjust the size of a glass panel and save a favorite.','lagoon'],
  ]],
]
export const screens=chapters.flatMap(([,group,rows])=>rows.map(([id,name,control,hint,theme='light'])=>
  ({id,name,group,control,hint,theme})))
export const screenFor=id=>screens.find(screen=>screen.id===id)
