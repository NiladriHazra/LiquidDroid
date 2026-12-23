(() => {
  try {
    if (localStorage.getItem('liquid-theme') === 'dark') {
      document.documentElement.dataset.theme = 'dark'
      document.querySelector('[name="theme-color"]').content = '#111214'
    }
  } catch { /* The initial appearance stays light without storage. */ }
})()
