(function () {
  if (window.__cartgenieAuthBridge) {
    return;
  }
  window.__cartgenieAuthBridge = true;

  var originalFetch = window.fetch;
  if (typeof originalFetch !== "function") {
    return;
  }

  window.fetch = function (input, init) {
    return originalFetch.apply(this, arguments).then(function (response) {
      captureAccessToken(input, response);
      return response;
    });
  };

  function captureAccessToken(input, response) {
    try {
      if (!response || !response.ok) {
        return;
      }
      var url = typeof input === "string" ? input : (input && input.url) || "";
      if (!/\/api\/v1\/auth\/(login|register|refresh)(\?|$)/.test(url)) {
        return;
      }
      response.clone().json().then(function (body) {
        if (body && typeof body.accessToken === "string" && body.accessToken) {
          applyBearer(body.accessToken);
        }
      }).catch(function () {});
    } catch (e) {}
  }

  function applyBearer(token) {
    var attempts = 0;
    var timer = setInterval(function () {
      fillBearerInputs(token);
      attempts += 1;
      if (attempts >= 10) {
        clearInterval(timer);
      }
    }, 200);
    fillBearerInputs(token);
  }

  function fillBearerInputs(token) {
    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, "value").set;
    document.querySelectorAll("input").forEach(function (input) {
      var label = (input.getAttribute("aria-label") || "") + " " + (input.getAttribute("placeholder") || "");
      if (label.indexOf("Bearer") === -1 && label.indexOf("Token") === -1) {
        return;
      }
      if (input.value === token) {
        return;
      }
      setter.call(input, token);
      input.dispatchEvent(new Event("input", { bubbles: true }));
      input.dispatchEvent(new Event("change", { bubbles: true }));
    });
  }
})();
