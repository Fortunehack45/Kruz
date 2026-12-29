// Adobe After Effects ExtendScript — Kruz Motion Studio (All 4 Styles, Official Mark Geometry)
// Run in After Effects: File > Scripts > Run Script File... > KruzMotionStudio.jsx
(function () {
  app.beginUndoGroup("Create Kruz Motion Studio Compositions");

  var BRAND_COLOR = [1.0, 79 / 255, 4 / 255]; // #FF4F04
  var WHITE_COLOR = [1, 1, 1];
  var BLACK_COLOR = [0, 0, 0];
  var CHARCOAL_COLOR = [0.114, 0.114, 0.122]; // #1D1D1F

  function createKruzMascotShapeLayer(comp, name, fillColor, eyeColor) {
    var layer = comp.layers.addShape();
    layer.name = name;
    layer.motionBlur = true;

    var contents = layer.property("ADBE Root Vectors Group");

    // 1. Official Kruz Rounded Triangle Body (centered around 50, 52)
    var bodyGroup = contents.addProperty("ADBE Vector Group");
    bodyGroup.name = "Kruz Triangle";
    var bodyVectors = bodyGroup.property("ADBE Vectors Group");
    var bodyPath = bodyVectors.addProperty("ADBE Vector Shape - Group");
    var triShape = new Shape();
    triShape.vertices = [
      [-5.2, -33.2],
      [5.2, -33.2],
      [39.2, 26.6],
      [34.2, 35.3],
      [-34.2, 35.3],
      [-39.2, 26.6]
    ];
    triShape.inTangents = [
      [-3.33, 5.87],
      [-3.47, -5.87],
      [-3.33, -5.8],
      [6.67, 0],
      [6.67, 0],
      [-3.33, 5.8]
    ];
    triShape.outTangents = [
      [3.47, -5.87],
      [3.33, 5.87],
      [3.33, 5.8],
      [-6.67, 0],
      [-6.67, 0],
      [3.33, -5.8]
    ];
    triShape.closed = true;
    bodyPath.property("ADBE Vector Shape").setValue(triShape);
    var bodyFill = bodyVectors.addProperty("ADBE Vector Graphic - Fill");
    bodyFill.property("ADBE Vector Fill Color").setValue(fillColor);

    // 2. Official Left Eye: 4.2x9.2 (rx=2.1) at (-6.3, -10.2), +23 deg
    var leftEye = contents.addProperty("ADBE Vector Group");
    leftEye.name = "Eye Left";
    var lVec = leftEye.property("ADBE Vectors Group");
    var lRect = lVec.addProperty("ADBE Vector Shape - Rect");
    lRect.property("ADBE Vector Rect Size").setValue([4.2, 9.2]);
    lRect.property("ADBE Vector Rect Roundness").setValue(2.1);
    lVec.addProperty("ADBE Vector Graphic - Fill").property("ADBE Vector Fill Color").setValue(eyeColor);
    leftEye.property("ADBE Vector Transform Group").property("ADBE Vector Position").setValue([-6.3, -10.2]);
    leftEye.property("ADBE Vector Transform Group").property("ADBE Vector Rotation").setValue(23);

    // 3. Official Right Eye: 4.2x9.2 (rx=2.1) at (+6.3, -10.2), -23 deg
    var rightEye = contents.addProperty("ADBE Vector Group");
    rightEye.name = "Eye Right";
    var rVec = rightEye.property("ADBE Vectors Group");
    var rRect = rVec.addProperty("ADBE Vector Shape - Rect");
    rRect.property("ADBE Vector Rect Size").setValue([4.2, 9.2]);
    rRect.property("ADBE Vector Rect Roundness").setValue(2.1);
    rVec.addProperty("ADBE Vector Graphic - Fill").property("ADBE Vector Fill Color").setValue(eyeColor);
    rightEye.property("ADBE Vector Transform Group").property("ADBE Vector Position").setValue([6.3, -10.2]);
    rightEye.property("ADBE Vector Transform Group").property("ADBE Vector Rotation").setValue(-23);

    return layer;
  }

  function applyEasyEase(prop) {
    var ease = new KeyframeEase(0, 75);
    for (var i = 1; i <= prop.numKeys; i++) {
      prop.setTemporalEaseAtKey(i, [ease], [ease]);
    }
  }

  // Comp 1: Style 1 — Framer Brand & UI Reel (1080x1080, 60fps, 12.0s)
  var c1 = app.project.items.addComp("Kruz_Style1_BrandReel", 1080, 1080, 1, 12.0, 60);
  c1.motionBlur = true;
  c1.bgColor = BLACK_COLOR;
  var m1 = createKruzMascotShapeLayer(c1, "Kruz Mascot", BRAND_COLOR, WHITE_COLOR);
  var s1 = m1.property("ADBE Transform Group").property("ADBE Scale");
  s1.setValueAtTime(0, [280, 280]);
  s1.setValueAtTime(1.2, [300, 300]);
  s1.setValueAtTime(6.0, [100, 100]);
  s1.setValueAtTime(10.0, [480, 480]);
  applyEasyEase(s1);

  // Comp 2: Style 2 — Yahoo Kinetic Elastic Morph (1080x1080, 60fps, 5.0s)
  var c2 = app.project.items.addComp("Kruz_Style2_ElasticMorph", 1080, 1080, 1, 5.0, 60);
  c2.motionBlur = true;
  c2.bgColor = BRAND_COLOR;
  var m2 = createKruzMascotShapeLayer(c2, "Kruz Mascot", WHITE_COLOR, BRAND_COLOR);
  var p2 = m2.property("ADBE Transform Group").property("ADBE Position");
  p2.setValueAtTime(0, [540, 240]);
  p2.setValueAtTime(1.25, [540, 280]);
  p2.setValueAtTime(1.85, [325, 536]);
  p2.setValueAtTime(3.95, [325, 536]);
  p2.setValueAtTime(4.78, [1260, 376]);
  applyEasyEase(p2);

  // Comp 3: Style 3 — Affinity Macro Vector Bezier Glide (1080x1080, 60fps, 7.0s)
  var c3 = app.project.items.addComp("Kruz_Style3_BezierMacro", 1080, 1080, 1, 7.0, 60);
  c3.motionBlur = true;
  c3.bgColor = BLACK_COLOR;
  var m3 = createKruzMascotShapeLayer(c3, "Kruz Mascot", CHARCOAL_COLOR, BLACK_COLOR);
  var s3 = m3.property("ADBE Transform Group").property("ADBE Scale");
  s3.setValueAtTime(0, [3432, 3432]);
  s3.setValueAtTime(2.4, [3608, 3608]);
  s3.setValueAtTime(4.8, [3168, 3168]);
  s3.setValueAtTime(6.15, [440, 440]);
  applyEasyEase(s3);
  try {
    var scriptFile = new File($.fileName);
    var audioFile = new File(scriptFile.parent.parent.fsName + "/public/audio/kruz-style-3-sound.wav");
    if (audioFile.exists) {
      var audioItem = app.project.importFile(new ImportOptions(audioFile));
      var audioLayer = c3.layers.add(audioItem);
      audioLayer.startTime = 0;
    }
  } catch (e) {}

  // Comp 4: Style 4 — Idem Haus Fixed-Anchor Match-Cut Reel (1080x1920, 60fps, 7.0s)
  var c4 = app.project.items.addComp("Kruz_Style4_MatchCut", 1080, 1920, 1, 7.0, 60);
  c4.motionBlur = true;
  c4.bgColor = BLACK_COLOR;
  var m4 = createKruzMascotShapeLayer(c4, "Kruz Center Anchor", BRAND_COLOR, WHITE_COLOR);
  m4.property("ADBE Transform Group").property("ADBE Position").setValue([540, 960]);
  m4.property("ADBE Transform Group").property("ADBE Scale").setValue([136, 136]);

  app.endUndoGroup();
  alert("Created all 4 Kruz Motion Studio compositions with official mark geometry (4.2x9.2 +/-23 deg eyes) & Motion Blur!");
})();
