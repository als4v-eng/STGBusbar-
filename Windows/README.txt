WINDOWS - Busbar Search (.exe installer)
Built by the workflow "Build Windows" (GitHub > Actions). Result: Busbar Search Setup ... .exe
Run it on any Windows 10/11 PC. Works offline. If SmartScreen warns: More info > Run anyway.
Run on your own PC without GitHub (needs Node.js): in this folder run  npm install  then  npm start
Build 53: printing is done by main.js + preload.js (hidden window). Upload the whole Windows folder, including preload.js.
Build 73: fixed the blank page when printing the supply diagram (the print document was missing the "dsk" class); the diagram now always fits one page; transformer and feeder labels no longer overlap symbols or each other; main.js waits for the hidden print window to paint.
