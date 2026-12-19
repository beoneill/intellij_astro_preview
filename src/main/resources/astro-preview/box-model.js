// Box model overlay for the Astro Preview panel, like Chrome's element inspector: while on,
// hovering an element shades its margin (orange), border (yellow), padding (green) and content
// (blue) and labels it with its size and spacing. Works inside same-origin frames too (the
// "All examples" view). Installed by the plugin; window.__astroBoxModel.set(true|false).
(function () {
  if (window.__astroBoxModel) return;
  var on = false;
  var docs = [];
  var COLORS = {
    margin: "rgba(246, 178, 107, 0.66)",
    border: "rgba(255, 229, 153, 0.66)",
    padding: "rgba(147, 196, 125, 0.55)",
    content: "rgba(111, 168, 220, 0.66)",
  };

  function px(v) {
    return parseFloat(v) || 0;
  }
  function round(n) {
    return Math.round(n * 10) / 10;
  }

  function install(doc) {
    if (!doc || docs.indexOf(doc) >= 0 || !doc.documentElement) return;
    docs.push(doc);
    var layer = doc.createElement("div");
    layer.setAttribute("data-astro-box-model", "");
    layer.style.cssText =
      "position:fixed;inset:0;pointer-events:none;z-index:2147483647;display:none;";
    var boxes = {};
    ["margin", "border", "padding", "content"].forEach(function (k) {
      var b = doc.createElement("div");
      b.style.cssText = "position:fixed;box-sizing:border-box;background:" + COLORS[k] + ";";
      layer.appendChild(b);
      boxes[k] = b;
    });
    var label = doc.createElement("div");
    label.style.cssText =
      "position:fixed;font:11px/1.4 -apple-system,system-ui,sans-serif;color:#fff;" +
      "background:#333740;border-radius:3px;padding:3px 6px;white-space:pre;" +
      "box-shadow:0 1px 4px rgba(0,0,0,.3);";
    layer.appendChild(label);
    doc.documentElement.appendChild(layer);
    doc.__astroBoxLayer = layer;

    function place(b, x, y, w, h) {
      b.style.left = x + "px";
      b.style.top = y + "px";
      b.style.width = Math.max(0, w) + "px";
      b.style.height = Math.max(0, h) + "px";
    }

    function show(el) {
      if (!el || el === layer || layer.contains(el) || el === doc.documentElement) {
        layer.style.display = "none";
        return;
      }
      var r = el.getBoundingClientRect();
      var s = doc.defaultView.getComputedStyle(el);
      var m = [px(s.marginTop), px(s.marginRight), px(s.marginBottom), px(s.marginLeft)];
      var bd = [
        px(s.borderTopWidth),
        px(s.borderRightWidth),
        px(s.borderBottomWidth),
        px(s.borderLeftWidth),
      ];
      var p = [px(s.paddingTop), px(s.paddingRight), px(s.paddingBottom), px(s.paddingLeft)];
      // Margins can be negative: shade only the positive part, as Chrome does.
      var mm = m.map(function (v) {
        return Math.max(0, v);
      });
      place(boxes.margin, r.left - mm[3], r.top - mm[0], r.width + mm[1] + mm[3], r.height + mm[0] + mm[2]);
      place(boxes.border, r.left, r.top, r.width, r.height);
      place(boxes.padding, r.left + bd[3], r.top + bd[0], r.width - bd[1] - bd[3], r.height - bd[0] - bd[2]);
      place(
        boxes.content,
        r.left + bd[3] + p[3],
        r.top + bd[0] + p[0],
        r.width - bd[1] - bd[3] - p[1] - p[3],
        r.height - bd[0] - bd[2] - p[0] - p[2],
      );
      // Cut the inner boxes out of the outer ones so each colour shows only its own band.
      boxes.margin.style.clipPath = ring(boxes.margin, boxes.border);
      boxes.border.style.clipPath = ring(boxes.border, boxes.padding);
      boxes.padding.style.clipPath = ring(boxes.padding, boxes.content);

      var tag = el.tagName.toLowerCase();
      var cls = (typeof el.className === "string" ? el.className : "")
        .split(/\s+/)
        .filter(function (c) {
          return c && c.indexOf("astro-") !== 0;
        })
        .slice(0, 3)
        .map(function (c) {
          return "." + c;
        })
        .join("");
      function four(a) {
        return a.every(function (v) {
          return v === a[0];
        })
          ? String(round(a[0]))
          : a.map(round).join(" ");
      }
      label.textContent =
        tag + cls + "  " + round(r.width) + " × " + round(r.height) +
        "\nmargin " + four(m) + "   padding " + four(p) +
        (bd.some(function (v) { return v; }) ? "   border " + four(bd) : "");
      var vw = doc.documentElement.clientWidth;
      var vh = doc.documentElement.clientHeight;
      layer.style.display = "block";
      var lw = label.offsetWidth;
      var lh = label.offsetHeight;
      var top = r.bottom + mm[2] + 6;
      if (top + lh > vh) top = Math.max(0, r.top - mm[0] - lh - 6);
      label.style.left = Math.min(Math.max(0, r.left), Math.max(0, vw - lw - 2)) + "px";
      label.style.top = top + "px";
    }

    function ring(outer, inner) {
      var ow = px(outer.style.width), oh = px(outer.style.height);
      var x = px(inner.style.left) - px(outer.style.left);
      var y = px(inner.style.top) - px(outer.style.top);
      var w = px(inner.style.width), h = px(inner.style.height);
      return (
        "polygon(evenodd, 0 0, " + ow + "px 0, " + ow + "px " + oh + "px, 0 " + oh + "px, 0 0, " +
        x + "px " + y + "px, " + (x + w) + "px " + y + "px, " + (x + w) + "px " + (y + h) + "px, " +
        x + "px " + (y + h) + "px, " + x + "px " + y + "px)"
      );
    }

    var last = null;
    doc.addEventListener(
      "mousemove",
      function (e) {
        if (!on) return;
        last = e.target;
        show(last);
      },
      true,
    );
    doc.addEventListener(
      "mouseleave",
      function () {
        layer.style.display = "none";
      },
      true,
    );
    doc.addEventListener(
      "scroll",
      function () {
        if (on && last) show(last);
      },
      true,
    );

    // Frames (the "All examples" view): install in each once it loads.
    function frames() {
      Array.prototype.forEach.call(doc.querySelectorAll("iframe"), function (f) {
        try {
          if (f.contentDocument && f.contentDocument.readyState !== "loading") install(f.contentDocument);
        } catch (err) {}
        if (!f.__astroBoxHooked) {
          f.__astroBoxHooked = true;
          f.addEventListener("load", function () {
            try {
              install(f.contentDocument);
            } catch (err) {}
          });
        }
      });
    }
    frames();
    new doc.defaultView.MutationObserver(frames).observe(doc.documentElement, {
      childList: true,
      subtree: true,
    });
  }

  window.__astroBoxModel = {
    set: function (value) {
      on = !!value;
      docs = docs.filter(function (d) {
        return d.defaultView;
      });
      if (!on) {
        docs.forEach(function (d) {
          if (d.__astroBoxLayer) d.__astroBoxLayer.style.display = "none";
        });
      }
    },
  };
  install(document);
})();
