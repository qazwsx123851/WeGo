document.addEventListener("click",s=>{let e=s.target.closest("[data-dev-toast]");if(!e)return;let t=JSON.parse(e.dataset.devToast);for(let o of Array.isArray(t)?t:[t])WeGo.ui.toast(o)});
