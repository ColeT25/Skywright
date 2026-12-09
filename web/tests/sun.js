// Record the outer sun halo in the renderer's world coordinates.
export function trackSun(page) {
  return page.addInitScript(() => {
    window.sunYs = [];
    const arc = CanvasRenderingContext2D.prototype.arc;
    CanvasRenderingContext2D.prototype.arc = function (x, y, radius, ...args) {
      if (this.canvas.id === "sky" && radius === 68) window.sunYs.push(y);
      return arc.call(this, x, y, radius, ...args);
    };
  });
}

export function sunY(page) {
  return page.evaluate(() => window.sunYs.at(-1));
}
