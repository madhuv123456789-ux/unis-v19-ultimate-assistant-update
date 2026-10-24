(function (root) {
  'use strict';

  const SVG = `
    <svg class="unis-avatar unis-conversational-avatar" xmlns="http://www.w3.org/2000/svg" viewBox="85 325 600 830" role="img" aria-label="Full-body blue assistant mascot in front of its intertwined U logo">
      <defs>
        <linearGradient id="unisConvBlue">
          <stop stop-color="#172451"/><stop offset=".5" stop-color="#295c96"/><stop offset="1" stop-color="#54a0c6"/>
        </linearGradient>
        <radialGradient id="unisConvDrop" cx="40%" cy="32%" r="78%">
          <stop stop-color="#428abb" stop-opacity="1"/><stop offset=".55" stop-color="#286da8" stop-opacity="1"/><stop offset="1" stop-color="#192d66" stop-opacity="1"/>
        </radialGradient>
        <clipPath id="unisConvHeadClip" clipPathUnits="userSpaceOnUse">
          <path d="M250 350H518V655Q505 737 384 737Q263 737 250 655Z"/>
        </clipPath>
        <path id="unisConvRearShape" d="M127 392C198 400 235 469 247 561C259 653 295 683 388 712C549 762 636 805 642 952L642 1107L588 1107C544 1107 529 1082 529 1026C528 909 480 865 359 837C217 804 127 722 125 590Z"/>
        <path id="unisConvFrontShape" d="M641 392C570 404 533 464 522 555C510 653 460 686 361 723C204 781 130 854 127 1001L127 1107L184 1107C224 1107 239 1088 240 1041C242 917 284 876 414 838C566 794 639 714 641 573Z"/>
      </defs>
      <g id="unisConvCharacter">
        <g id="unisConvBody" data-avatar-part="body">
          <g id="unisConvRearRibbon" data-avatar-part="rear-ribbon">
            <use href="#unisConvRearShape" fill="#295c96" stroke="#11171b" stroke-width="12" stroke-linejoin="round"/>
            <path d="M128 394C185 421 207 481 216 570C228 680 288 717 391 745C549 788 610 851 613 967L614 1105L586 1105C557 1097 555 1069 554 1024C554 897 491 844 365 812C222 776 144 709 128 579Z" fill="url(#unisConvBlue)"/>
            <path d="M130 455C156 490 162 564 177 622C204 725 280 758 382 788C501 822 566 874 570 969C547 867 475 842 364 816C233 785 147 716 130 623Z" fill="url(#unisConvBlue)"/>
            <path d="M130 455C156 490 162 564 177 622C204 725 280 758 382 788C501 822 566 874 570 969C547 867 475 842 364 816C233 785 147 716 130 623Z" fill="#090e18" opacity=".45"/>
          </g>
          <g id="unisConvHead" data-avatar-part="head" data-avatar-head="true" clip-path="url(#unisConvHeadClip)">
            <g transform="translate(0 8)">
            <path d="M384 383C365 426 330 459 307 495C286 527 277 552 280 585C283 639 321 675 383 676C445 677 485 638 488 582C490 542 471 511 448 478C421 439 399 408 384 383Z" fill="#286da8"/>
            <path d="M384 383C365 426 330 459 307 495C286 527 277 552 280 585C283 639 321 675 383 676C445 677 485 638 488 582C490 542 471 511 448 478C421 439 399 408 384 383Z" fill="url(#unisConvDrop)" fill-opacity="1" stroke="#3c78a8" stroke-width="3"/>
            <g aria-hidden="true">
              <path d="M379 408C375 427 370 445 361 452C352 458 360 441 366 431Z" fill="#b6d7e8" opacity=".72"/>
              <ellipse cx="341" cy="483" rx="12" ry="27" transform="rotate(37 341 483)" fill="#b9d6e8" opacity=".72"/>
              <ellipse cx="317" cy="518" rx="5" ry="9" transform="rotate(30 317 518)" fill="#b9d6e8" opacity=".55"/>
              <path d="M451 492C468 518 476 539 476 554" fill="none" stroke="#8dc7df" stroke-width="5" stroke-linecap="round" opacity=".44"/>
            </g>
            <g id="unisConvFace">
              <path id="unisConvBrowL" d="M326 522Q344 515 361 522" fill="none" stroke="#173457" stroke-width="4" stroke-linecap="round" opacity=".78"/>
              <path id="unisConvBrowR" d="M405 522Q422 515 439 522" fill="none" stroke="#173457" stroke-width="4" stroke-linecap="round" opacity=".78"/>
              <g id="unisConvEyeL">
                <g id="unisConvPupilL"><ellipse cx="344" cy="547" rx="15" ry="17" fill="#080e15"/><circle cx="339" cy="540" r="4.5" fill="#fff"/><circle cx="350" cy="553" r="2.4" fill="#fff" opacity=".8"/></g>
                <g id="unisConvLidL" class="avatar-eyelid"><ellipse cx="344" cy="547" rx="15" ry="17" fill="#347baa" stroke="#28699a" stroke-width="1.5"/><path d="M330 547Q344 551 358 547" fill="none" stroke="#183b68" stroke-width="2.5" stroke-linecap="round"/></g>
              </g>
              <g id="unisConvEyeR">
                <g id="unisConvPupilR"><ellipse cx="422" cy="547" rx="15" ry="17" fill="#080e15"/><circle cx="417" cy="540" r="4.5" fill="#fff"/><circle cx="428" cy="553" r="2.4" fill="#fff" opacity=".8"/></g>
                <g id="unisConvLidR" class="avatar-eyelid"><ellipse cx="422" cy="547" rx="15" ry="17" fill="#347baa" stroke="#28699a" stroke-width="1.5"/><path d="M408 547Q422 551 436 547" fill="none" stroke="#183b68" stroke-width="2.5" stroke-linecap="round"/></g>
              </g>
              <g id="unisConvMouth">
                <path id="unisConvSmile" d="M351 587Q383 619 416 587" fill="none" stroke="#07121d" stroke-width="6" stroke-linecap="round"/>
                <ellipse id="unisConvMouthOpen" cx="383" cy="597" rx="17" ry="2" fill="#101a2d" opacity="0"/>
                <path id="unisConvMouthInner" d="M370 602Q383 608 396 602" fill="none" stroke="#91a9dc" stroke-width="2" stroke-linecap="round" opacity="0"/>
              </g>
            </g>
            </g>
          </g>
          <g id="unisConvFrontRibbon" data-avatar-part="front-ribbon">
            <use href="#unisConvFrontShape" fill="#295c96" stroke="#11171b" stroke-width="12" stroke-linejoin="round"/>
            <path d="M638 394C574 426 556 490 547 570C536 673 473 718 368 756C213 813 148 889 145 1019L145 1105L178 1105C207 1092 211 1070 213 1028C219 903 280 850 408 812C551 770 610 698 620 573L638 451Z" fill="url(#unisConvBlue)"/>
            <path d="M641 477C612 506 608 549 600 598C579 725 505 774 397 811C264 858 215 926 207 1043C205 1073 195 1095 180 1107L196 1105C224 1094 229 1075 232 1041C242 922 287 876 417 838C568 794 639 712 641 573Z" fill="url(#unisConvBlue)"/>
            <path d="M641 477C612 506 608 549 600 598C579 725 505 774 397 811C264 858 215 926 207 1043C205 1073 195 1095 180 1107L196 1105C224 1094 229 1075 232 1041C242 922 287 876 417 838C568 794 639 712 641 573Z" fill="#0b1117" opacity=".45"/>
            <path d="M632 399C574 438 560 497 550 573C536 680 473 721 368 759C211 815 151 890 147 1020L146 1091" fill="none" stroke="#528db9" stroke-width="7"/>
            <path d="M638 452C596 481 587 527 578 590C560 703 491 747 383 786C245 836 181 912 176 1038" fill="none" stroke="#6b9ac4" stroke-width="4" opacity=".55"/>
          </g>
          <g id="unisConvDancer" data-avatar-part="dancer" aria-hidden="true">
            <g id="unisConvLeftLeg" transform="translate(362 808)">
              <path d="M0 0Q-14 42-10 90" fill="none" stroke="#10182b" stroke-width="38" stroke-linecap="round"/>
              <path d="M0 0Q-14 42-10 90" fill="none" stroke="#263b66" stroke-width="27" stroke-linecap="round"/>
              <path d="M0 6Q-9 43-10 72" fill="none" stroke="#4778ad" stroke-width="4" stroke-linecap="round" opacity=".8"/>
              <g id="unisConvLeftShin" transform="translate(-10 87)">
                <path d="M0 0Q-7 37 1 73" fill="none" stroke="#10182b" stroke-width="34" stroke-linecap="round"/>
                <path d="M0 0Q-7 37 1 73" fill="none" stroke="#1a2d50" stroke-width="24" stroke-linecap="round"/>
                <path d="M-3 8Q-7 39 1 61" fill="none" stroke="#4778ad" stroke-width="3" stroke-linecap="round" opacity=".75"/>
                <path d="M-7 67Q-2 60 8 67L24 77Q29 81 25 88L-7 88Q-15 85-13 77Z" fill="#e3f1ff" stroke="#10182b" stroke-width="5" stroke-linejoin="round"/>
                <path d="M-8 77H24M-2 70L2 77M7 70L10 77" fill="none" stroke="#3f82ba" stroke-width="3" stroke-linecap="round"/>
              </g>
            </g>
            <g id="unisConvRightLeg" transform="translate(405 808)">
              <path d="M0 0Q14 42 10 90" fill="none" stroke="#10182b" stroke-width="38" stroke-linecap="round"/>
              <path d="M0 0Q14 42 10 90" fill="none" stroke="#263b66" stroke-width="27" stroke-linecap="round"/>
              <path d="M0 6Q9 43 10 72" fill="none" stroke="#4778ad" stroke-width="4" stroke-linecap="round" opacity=".8"/>
              <g id="unisConvRightShin" transform="translate(10 87)">
                <path d="M0 0Q7 37-1 73" fill="none" stroke="#10182b" stroke-width="34" stroke-linecap="round"/>
                <path d="M0 0Q7 37-1 73" fill="none" stroke="#1a2d50" stroke-width="24" stroke-linecap="round"/>
                <path d="M3 8Q7 39-1 61" fill="none" stroke="#4778ad" stroke-width="3" stroke-linecap="round" opacity=".75"/>
                <path d="M7 67Q2 60-8 67L-24 77Q-29 81-25 88L7 88Q15 85 13 77Z" fill="#e3f1ff" stroke="#10182b" stroke-width="5" stroke-linejoin="round"/>
                <path d="M8 77H-24M2 70L-2 77M-7 70L-10 77" fill="none" stroke="#3f82ba" stroke-width="3" stroke-linecap="round"/>
              </g>
            </g>
            <g id="unisConvTorso">
              <path d="M354 660Q383 648 412 660L437 690L425 788Q383 814 341 788L329 690Z" fill="#122443" stroke="#10182b" stroke-width="8" stroke-linejoin="round"/>
              <path d="M354 666Q383 656 412 666L426 693L416 778Q383 796 350 778L340 693Z" fill="url(#unisConvBlue)"/>
              <path d="M355 669L383 688L411 669L402 699L364 699Z" fill="#eaf4ff" stroke="#243c63" stroke-width="3" stroke-linejoin="round"/>
              <path d="M383 691L375 705L383 748L391 705Z" fill="#172451"/>
              <path d="M355 758Q383 769 411 758" fill="none" stroke="#72b7e4" stroke-width="4" opacity=".8"/>
              <circle cx="383" cy="721" r="3" fill="#e6f5ff"/>
              <circle cx="383" cy="738" r="3" fill="#e6f5ff"/>
            </g>
            <g id="unisConvLeftArm" transform="translate(346 674)">
              <path d="M0 0Q-31 22-39 70" fill="none" stroke="#10182b" stroke-width="31" stroke-linecap="round"/>
              <path d="M0 0Q-31 22-39 70" fill="none" stroke="#286da8" stroke-width="21" stroke-linecap="round"/>
              <path d="M-4 9Q-27 28-33 57" fill="none" stroke="#73b7e3" stroke-width="4" stroke-linecap="round" opacity=".8"/>
              <g id="unisConvLeftForearm" transform="translate(-39 68)">
                <path d="M0 0Q-9 23-2 44" fill="none" stroke="#10182b" stroke-width="26" stroke-linecap="round"/>
                <path d="M0 0Q-9 23-2 44" fill="none" stroke="#54a0c6" stroke-width="17" stroke-linecap="round"/>
                <path d="M-10 39Q-2 32 7 39L13 47L8 57L0 54L-5 63L-12 58L-16 48Z" fill="#e8c7b1" stroke="#10182b" stroke-width="4" stroke-linejoin="round"/>
                <path d="M-8 47L4 45M-6 54L2 52" fill="none" stroke="#bd8e78" stroke-width="2.5" stroke-linecap="round"/>
              </g>
            </g>
            <g id="unisConvRightArm" transform="translate(420 674)">
              <path d="M0 0Q31 22 39 70" fill="none" stroke="#10182b" stroke-width="31" stroke-linecap="round"/>
              <path d="M0 0Q31 22 39 70" fill="none" stroke="#286da8" stroke-width="21" stroke-linecap="round"/>
              <path d="M4 9Q27 28 33 57" fill="none" stroke="#73b7e3" stroke-width="4" stroke-linecap="round" opacity=".8"/>
              <g id="unisConvRightForearm" transform="translate(39 68)">
                <path d="M0 0Q9 23 2 44" fill="none" stroke="#10182b" stroke-width="26" stroke-linecap="round"/>
                <path d="M0 0Q9 23 2 44" fill="none" stroke="#54a0c6" stroke-width="17" stroke-linecap="round"/>
                <path d="M10 39Q2 32-7 39L-13 47L-8 57L0 54L5 63L12 58L16 48Z" fill="#e8c7b1" stroke="#10182b" stroke-width="4" stroke-linejoin="round"/>
                <path d="M8 47L-4 45M6 54L-2 52" fill="none" stroke="#bd8e78" stroke-width="2.5" stroke-linecap="round"/>
              </g>
            </g>
          </g>
        </g>
      </g>
    </svg>`;

  const STATES = new Set(["idle", "greeting", "listening", "thinking", "speaking", "happy", "confused", "error", "dancing", "celebrating"]);
  const EMOTIONS = new Set(["neutral", "happy", "confused", "apologetic", "focused"]);
  const VISEMES = {
    rest: [0, 0, 0], open: [.78, .2, 0], wide: [.48, 1, 0], rounded: [.66, 0, 1], closed: [0, .35, 0]
  };
  const POSES = {
    idle: [0, 0, 0, 0, 0, 1, 1, 0, 0],
    greeting: [0, -6, 1.8, -1.1, 1.5, 1.006, 1.009, -.003, .005],
    listening: [0, -1, -.45, -.15, .18, 1, 1.002, .001, -.001],
    thinking: [-3, 2, -2.1, -.65, .4, .998, .996, -.002, .003],
    speaking: [0, 0, .3, .12, -.12, 1, 1, .001, -.001],
    happy: [0, -5, .7, -.6, .9, 1.008, 1.012, -.003, .005],
    confused: [-2, 1, 4, -.8, .3, 1, .998, .004, -.003],
    error: [0, 4, -1, .45, -.35, .994, .99, .001, -.001],
    dancing: [0, -1, 0, -1.4, 1.5, 1, 1, 0, 0],
    celebrating: [0, -5, 1, -.8, 1, 1.008, 1.01, -.003, .005]
  };
  const LIMB_POSES = {
    idle: [-3, 8, 3, -8, 0, 0, 0, 0],
    greeting: [-3, 8, 3, -8, 0, 0, 0, 0],
    listening: [-5, 10, 5, -10, 0, 0, 0, 0],
    thinking: [-8, 18, 8, -18, 0, 0, 0, 0],
    speaking: [-3, 8, 3, -8, 0, 0, 0, 0],
    happy: [-20, 12, 20, -12, 0, 0, 0, 0],
    confused: [-8, 14, 8, -14, 0, 0, 0, 0],
    error: [-5, 16, 5, -16, 0, 0, 0, 0],
    dancing: [-3, 8, 3, -8, 0, 0, 0, 0],
    celebrating: [-20, 12, 20, -12, 0, 0, 0, 0]
  };
  const DANCE_CHOREOGRAPHY = [
    [0, 0, 0, 0, 0, 0, 0, 0, 0],
    [2, -1, -3, -5, 2, -.004, .006, -.008, .003],
    [-3, -2, -7, 5, -4, .004, -.012, .005, -.006],
    [1, 0, -3, 8, -6, -.003, .004, .01, -.004],
    [4, -3, 0, 3, -2, .006, .012, -.004, .008],
    [-2, -1, 4, -7, 8, -.005, -.008, .012, -.009],
    [-3, 1, 7, -4, 6, .003, -.01, -.009, .006],
    [2, 0, 3, 9, -8, -.004, .006, .006, -.012],
    [3, -3, -2, 5, 0, .005, .009, -.012, .007],
    [0, 0, -6, -9, 8, -.003, -.008, .014, -.01],
    [-4, 2, -1, 4, -7, .004, -.012, -.006, .008],
    [1, -2, 4, 7, 4, -.005, .006, .01, -.006],
    [4, 0, 7, -5, -9, .006, .014, -.012, .012],
    [0, -3, 2, -8, 9, -.004, -.01, .01, -.014],
    [-2, 1, -4, 6, -5, .003, .008, -.006, .008],
    [1, 0, -2, -3, 3, -.002, -.002, .004, -.004],
    [0, 0, 0, 0, 0, 0, 0, 0, 0]
  ];
  const DANCE_LIMB_CHOREOGRAPHY = [
    [0, 0, 0, 0, -3, 5, 3, 5],
    [28, 12, -22, -8, -8, 8, 8, 8],
    [68, 25, -50, 18, -14, 10, 13, 12],
    [112, 18, -82, 32, 12, 34, -12, 10],
    [72, 40, -112, 24, 20, 14, -22, 36],
    [18, 35, -72, 48, -19, 12, 21, 34],
    [86, 22, -100, 14, -8, 8, 9, 8],
    [124, 18, -128, 18, 0, 28, 0, 28],
    [82, 42, -45, 44, 18, 15, -18, 15],
    [20, 38, -118, 20, -22, 10, 23, 38],
    [98, 18, -80, 42, 16, 34, -14, 10],
    [48, 46, -18, 38, -12, 10, 13, 10],
    [115, 12, -112, 14, -2, 30, 2, 30],
    [68, 45, -72, 45, 18, 12, -18, 12],
    [28, 18, -30, 16, -8, 8, 8, 8],
    [10, 8, -8, -6, -3, 4, 3, 4],
    [0, 0, 0, 0, -3, 5, 3, 5]
  ];
  const TRANSIENT = { greeting: [1750, "idle"], happy: [1500, "idle"], error: [1800, "idle"], dancing: [4200, "idle"], celebrating: [3200, "idle"] };
  const clamp = (value, min, max) => Math.max(min, Math.min(max, value));
  const mix = (a, b, t) => a + (b - a) * t;
  const damp = (a, b, rate, dt) => mix(a, b, 1 - Math.exp(-rate * dt));

  function create(mount, options = {}) {
    if (!(mount instanceof Element)) throw new TypeError("Avatar mount must be a DOM element.");
    mount.innerHTML = SVG;
    const svg = mount.querySelector(".unis-conversational-avatar");
    const q = (id) => svg.querySelector(`#unisConv${id}`);
    const el = {
      root: svg, body: q("Body"), head: q("Head"), rear: q("RearRibbon"), front: q("FrontRibbon"),
      pupilL: q("PupilL"), pupilR: q("PupilR"), lidL: q("LidL"), lidR: q("LidR"),
      browL: q("BrowL"), browR: q("BrowR"), smile: q("Smile"), mouthOpen: q("MouthOpen"), mouthInner: q("MouthInner"),
      leftArm: q("LeftArm"), leftForearm: q("LeftForearm"), rightArm: q("RightArm"), rightForearm: q("RightForearm"),
      leftLeg: q("LeftLeg"), leftShin: q("LeftShin"), rightLeg: q("RightLeg"), rightShin: q("RightShin")
    };
    const media = window.matchMedia("(prefers-reduced-motion: reduce)");
    const reduced = options.reducedMotion === true || (options.reducedMotion !== false && media.matches);
    let state = "idle", mood = { name: "neutral", intensity: 0 }, amplitude = 0, voiced = false, visemeDriven = false;
    let attention = { x: 0, y: 0 }, gaze = { x: 0, y: 0 };
    let mouth = [...VISEMES.rest], targetMouth = [...VISEMES.rest];
    let start = performance.now(), last = start, clock = 0, nextBlink = 2800, blinkStart = -1;
    let raf = 0, destroyed = false, paused = false, hidden = document.hidden, outOfView = false;
    let action = null;
    const listeners = [];

    function addListener(target, name, handler) {
      target.addEventListener(name, handler);
      listeners.push([target, name, handler]);
    }
    function canRun() { return !destroyed && !paused && !hidden && !outOfView; }
    function stopLoop() {
      if (raf) cancelAnimationFrame(raf);
      raf = 0;
      last = 0;
    }
    function startLoop() {
      if (canRun() && !raf) {
        last = 0;
        raf = requestAnimationFrame(frame);
      }
    }
    function finishAction(completed) {
      if (action !== completed) return;
      action = null;
      if (completed.timer) window.clearTimeout(completed.timer);
      completed.resolve?.();
      if (completed.nextState && state === completed.state) setState(completed.nextState);
    }
    function scheduleAction(nextAction) {
      action = nextAction;
      nextAction.timer = window.setTimeout(() => finishAction(nextAction), nextAction.duration * 1000);
    }
    function currentPose() {
      const pose = [...POSES[state], ...LIMB_POSES[state]];
      if (mood.name === "happy") { pose[1] -= 2 * mood.intensity; pose[5] += .003 * mood.intensity; }
      if (mood.name === "confused") { pose[2] += 2.2 * mood.intensity; pose[8] += .002 * mood.intensity; }
      if (mood.name === "apologetic") { pose[1] += 2 * mood.intensity; pose[2] -= .6 * mood.intensity; }
      if (mood.name === "focused") pose[1] += mood.intensity;
      if (state === "speaking" && !reduced && amplitude > .015) {
        const speechWeight = clamp(amplitude, 0, 1);
        pose[1] += (Math.sin(clock * 3.1) * 1.15 + Math.sin(clock * 7.2) * .4) * speechWeight;
        pose[2] += Math.sin(clock * 2.4 + .5) * .7 * speechWeight;
        pose[4] += Math.sin(clock * 3.6) * .45 * speechWeight;
        const gestureBeat = Math.sin(clock * 2.6);
        pose[9] += Math.max(0, gestureBeat) * 16 * speechWeight;
        pose[10] += Math.max(0, -gestureBeat) * 12 * speechWeight;
        pose[11] -= Math.max(0, -gestureBeat) * 16 * speechWeight;
        pose[12] -= Math.max(0, gestureBeat) * 12 * speechWeight;
        pose[13] += Math.sin(clock * 1.3) * 2 * speechWeight;
        pose[15] -= Math.sin(clock * 1.3) * 2 * speechWeight;
      }
      if (action) {
        const p = clamp((clock - action.start) / action.duration, 0, 1);
        const envelope = Math.sin(Math.PI * p);
        if (action.kind === "nod") pose[1] += Math.sin(Math.PI * p * 2) * 3.2 * envelope;
        if (action.kind === "greet") {
          const lift = envelope * (p > .2 && p < .76 ? 1 : .3);
          pose[1] -= 3.5 * lift; pose[4] += 2.2 * lift; pose[8] += .004 * lift;
          pose[11] -= 100 * lift;
          pose[12] += Math.sin((clock - action.start) * 18) * 20 * lift;
        }
        if (action.kind === "dance") {
          const groove = Math.sin((clock - action.start) * Math.PI * 3.2);
          const progress = clamp(p, 0, 1) * (DANCE_CHOREOGRAPHY.length - 1);
          const index = Math.floor(progress);
          const fraction = progress - index;
          const smooth = fraction * fraction * (3 - 2 * fraction);
          const from = DANCE_CHOREOGRAPHY[index];
          const to = DANCE_CHOREOGRAPHY[Math.min(index + 1, DANCE_CHOREOGRAPHY.length - 1)];
          const strength = [2.7, 1.5, 1.55, 1.5, 1.5, 1.5, 1.5, 1.6, 1.6];
          for (let poseIndex = 0; poseIndex < strength.length; poseIndex += 1) {
            pose[poseIndex] += mix(from[poseIndex], to[poseIndex], smooth) * strength[poseIndex] * envelope;
          }
          pose[1] += Math.sin((clock - action.start) * Math.PI * 1.6 + .8) * 1.8 * envelope;
          pose[2] += Math.sin((clock - action.start) * Math.PI * 1.6) * 2.2 * envelope;
          pose[3] += groove * 2.8 * envelope;
          pose[4] -= groove * 3.1 * envelope;
          const limbProgress = p * (DANCE_LIMB_CHOREOGRAPHY.length - 1);
          const limbIndex = Math.floor(limbProgress);
          const limbFraction = limbProgress - limbIndex;
          const limbSmooth = limbFraction * limbFraction * (3 - 2 * limbFraction);
          const limbFrom = DANCE_LIMB_CHOREOGRAPHY[limbIndex];
          const limbTo = DANCE_LIMB_CHOREOGRAPHY[Math.min(limbIndex + 1, DANCE_LIMB_CHOREOGRAPHY.length - 1)];
          for (let jointIndex = 0; jointIndex < limbFrom.length; jointIndex += 1) {
            pose[9 + jointIndex] = mix(limbFrom[jointIndex], limbTo[jointIndex], limbSmooth) * envelope;
          }
        }
        if (action.kind === "celebrate") {
          const beat = Math.sin((clock - action.start) * 4.5);
          pose[2] += beat * 1.15 * envelope;
          pose[3] -= beat * 1.25 * envelope;
          pose[4] += beat * 1.45 * envelope;
          pose[7] -= beat * .008 * envelope;
          pose[8] += beat * .01 * envelope;
          pose[1] -= Math.max(0, beat) * 2 * envelope;
        }
      }
      return pose;
    }
    function render(pose, dt, seconds) {
      gaze.x = damp(gaze.x, attention.x, reduced ? 1 : 8, dt);
      gaze.y = damp(gaze.y, attention.y, reduced ? 1 : 8, dt);
      const breath = !reduced && (state === "idle" || state === "listening") ? Math.sin(seconds * 1.35) * .0014 : 0;
      const danceProgress = action?.kind === "dance" ? clamp((clock - action.start) / action.duration, 0, 1) : 0;
      const danceEnvelope = reduced ? 0 : Math.sin(Math.PI * danceProgress);
      const danceBeat = (clock - (action?.start || 0)) * Math.PI * 3.2;
      const danceX = action?.kind === "dance" ? Math.sin(danceBeat * .5) * 22 * danceEnvelope : 0;
      const danceY = action?.kind === "dance" ? -Math.max(0, Math.sin(danceBeat)) * 24 * danceEnvelope : 0;
      el.body.setAttribute("transform", `translate(${(384 + danceX).toFixed(2)} ${(754 + pose[0] + danceY).toFixed(2)}) scale(${(pose[5] + breath).toFixed(5)} ${(pose[6] - breath).toFixed(5)}) translate(-384 -754)`);
      el.rear.setAttribute("transform", `rotate(${pose[3].toFixed(2)} 384 754) matrix(1 0 ${pose[7].toFixed(5)} 1 ${(-pose[7] * 754).toFixed(2)} 0)`);
      el.front.setAttribute("transform", `rotate(${pose[4].toFixed(2)} 384 754) matrix(1 0 ${pose[8].toFixed(5)} 1 ${(-pose[8] * 754).toFixed(2)} 0)`);
      el.head.setAttribute("transform", `translate(0 ${pose[1].toFixed(2)}) rotate(${pose[2].toFixed(2)} 384 535)`);
      const jointAngles = Array.from({ length: 8 }, (_, index) => (pose[index + 9] || 0).toFixed(2));
      el.leftArm.setAttribute("transform", `translate(346 674) rotate(${jointAngles[0]})`);
      el.leftForearm.setAttribute("transform", `translate(-39 68) rotate(${jointAngles[1]})`);
      el.rightArm.setAttribute("transform", `translate(420 674) rotate(${jointAngles[2]})`);
      el.rightForearm.setAttribute("transform", `translate(39 68) rotate(${jointAngles[3]})`);
      el.leftLeg.setAttribute("transform", `translate(362 808) rotate(${jointAngles[4]})`);
      el.leftShin.setAttribute("transform", `translate(-10 87) rotate(${jointAngles[5]})`);
      el.rightLeg.setAttribute("transform", `translate(405 808) rotate(${jointAngles[6]})`);
      el.rightShin.setAttribute("transform", `translate(10 87) rotate(${jointAngles[7]})`);
      const dx = (gaze.x * 4).toFixed(2), dy = (gaze.y * 3).toFixed(2);
      el.pupilL.setAttribute("transform", `translate(${dx} ${dy})`);
      el.pupilR.setAttribute("transform", `translate(${dx} ${dy})`);
      const brow = state === "confused" || mood.name === "confused" ? .55 : state === "thinking" ? .3 : 0;
      el.browL?.setAttribute("transform", `translate(0 ${(-brow * 3).toFixed(2)}) rotate(${(-brow * 4).toFixed(2)} 340 523)`);
      el.browR?.setAttribute("transform", `translate(0 ${(-brow * 3).toFixed(2)}) rotate(${(brow * 3).toFixed(2)} 424 523)`);
      if (!reduced) {
        if (blinkStart < 0 && seconds * 1000 >= nextBlink) blinkStart = seconds * 1000;
        let lid = 0;
        if (blinkStart >= 0) {
          const progress = (seconds * 1000 - blinkStart) / 145;
          lid = progress < .5 ? progress * 2 : (1 - progress) * 2;
          if (progress >= 1) { blinkStart = -1; nextBlink = seconds * 1000 + 3000 + Math.random() * 2600; lid = 0; }
        }
        el.lidL.style.opacity = lid.toFixed(3);
        el.lidR.style.opacity = lid.toFixed(3);
      }
      if (voiced) targetMouth = [clamp(amplitude * .95, 0, .82), .48, 0];
      mouth = mouth.map((value, index) => damp(value, targetMouth[index], 14, dt));
      const [open, wide, round] = mouth;
      const width = mix(15, 19, wide) * (1 - round * .18);
      const height = Math.max(1.4, open * 12);
      const smileWidth = 32 + 7 * wide - 5 * round;
      const smileDepth = mix(619, 590, Math.max(round, wide * .7));
      el.smile.setAttribute("d", `M${383 - smileWidth} 587Q383 ${smileDepth} ${383 + smileWidth} 587`);
      el.smile.setAttribute("opacity", (1 - clamp(open * 1.7, 0, .95)).toFixed(3));
      el.mouthOpen.setAttribute("rx", width.toFixed(2));
      el.mouthOpen.setAttribute("ry", height.toFixed(2));
      el.mouthOpen.setAttribute("opacity", clamp(open * 2.1, 0, 1).toFixed(3));
      el.mouthInner.setAttribute("opacity", clamp(open * 1.2, 0, .9).toFixed(3));
    }
    function frame(now) {
      raf = 0;
      if (!canRun()) return;
      const dt = last ? clamp((now - last) / 1000, 0, .05) : 0;
      last = now;
      clock += dt;
      const target = currentPose();
      const current = el._pose || [...POSES.idle];
      const amount = reduced ? 1 : 1 - Math.exp(-6.5 * dt);
      const pose = Array.from({ length: Math.max(current.length, target.length) }, (_, index) =>
        mix(current[index] ?? 0, target[index] ?? 0, amount));
      el._pose = pose;
      render(pose, dt, (now - start) / 1000);
      if (action && clock - action.start >= action.duration) finishAction(action);
      if (canRun() && !raf) raf = requestAnimationFrame(frame);
    }
    function clearAction() {
      if (action) {
        if (action.timer) window.clearTimeout(action.timer);
        action.resolve?.();
      }
      action = null;
    }
    function setState(name, options = {}) {
      if (destroyed) throw new Error("Avatar has been destroyed.");
      const mapped = ({ working: "thinking", alert: "listening", sad: "error", curious: "confused", excited: "happy", asleep: "idle" })[name] || name;
      if (!STATES.has(mapped)) throw new TypeError(`Unknown avatar state: ${String(name)}.`);
      const transient = TRANSIENT[mapped];
      const duration = options.duration ?? transient?.[0];
      if (duration !== undefined && (!Number.isFinite(duration) || duration <= 0)) throw new TypeError("Avatar state duration must be positive.");
      clearAction();
      state = mapped;
      if (mapped === "happy") setMood("happy");
      else if (mapped === "confused") setMood("confused");
      else if (mapped === "error") setMood("apologetic");
      else if (mapped === "thinking") setMood("focused");
      else setMood("neutral");
      if (mapped !== "speaking") { amplitude = 0; voiced = false; visemeDriven = false; targetMouth = [...VISEMES.rest]; }
      svg.dataset.avatarState = mapped;
      if (duration && !reduced) scheduleAction({ kind: mapped === "greeting" ? "greet" : mapped === "dancing" ? "dance" : mapped === "celebrating" ? "celebrate" : mapped, start: clock, duration: duration / 1000, nextState: options.nextState ?? transient?.[1], state: mapped });
      mount.dispatchEvent(new CustomEvent("avatarstatechange", { bubbles: true, detail: { state: mapped } }));
      startLoop();
      return controller;
    }
    function setMood(name, options = {}) {
      const mapped = ({ excited: "happy", curious: "confused", sad: "apologetic", sleepy: "neutral" })[name] || name;
      if (!EMOTIONS.has(mapped)) throw new TypeError(`Unknown avatar mood: ${String(name)}.`);
      const intensity = options.intensity ?? .7;
      if (!Number.isFinite(intensity)) throw new TypeError("Avatar mood intensity must be finite.");
      mood = { name: mapped, intensity: clamp(intensity, 0, 1) };
      startLoop();
      return controller;
    }
    function setAttention(target) {
      if (target == null) attention = { x: 0, y: 0 };
      else {
        if (!Number.isFinite(target.x ?? 0) || !Number.isFinite(target.y ?? 0)) throw new TypeError("Avatar attention coordinates must be finite.");
        attention = { x: clamp(target.x ?? 0, -1, 1), y: clamp(target.y ?? 0, -1, 1) };
      }
      startLoop();
      return controller;
    }
    function setAmplitude(value) {
      if (!Number.isFinite(value)) throw new TypeError("Avatar amplitude must be finite.");
      amplitude = clamp(value, 0, 1);
      voiced = amplitude > .015 && !visemeDriven;
      if (amplitude <= .015) {
        visemeDriven = false;
        targetMouth = [...VISEMES.rest];
      }
      startLoop();
      return controller;
    }
    function setSpeechFeatures(features = {}) {
      if (typeof features !== "object" || !Number.isFinite(features.amplitude ?? 0)) throw new TypeError("Invalid avatar speech features.");
      amplitude = clamp(features.amplitude ?? 0, 0, 1);
      if (features.viseme !== undefined) {
        const { name, weight = 1 } = features.viseme;
        if (!Object.prototype.hasOwnProperty.call(VISEMES, name) || !Number.isFinite(weight)) throw new TypeError("Invalid avatar viseme.");
        const amount = clamp(weight, 0, 1);
        targetMouth = VISEMES[name].map((value, index) => mix(VISEMES.rest[index], value, amount));
        visemeDriven = true;
      }
      if (amplitude <= .015 && features.viseme === undefined) {
        visemeDriven = false;
        targetMouth = [...VISEMES.rest];
      }
      voiced = !visemeDriven && (features.isVoiced ?? amplitude > .035);
      if (!voiced && !visemeDriven) {
        amplitude = 0;
        targetMouth = [...VISEMES.rest];
      }
      startLoop();
      return controller;
    }
    function setViseme({ name, weight = 1 } = {}) {
      if (!Object.prototype.hasOwnProperty.call(VISEMES, name) || !Number.isFinite(weight)) throw new TypeError("Invalid avatar viseme.");
      const amount = clamp(weight, 0, 1);
      targetMouth = VISEMES[name].map((value, index) => mix(VISEMES.rest[index], value, amount));
      visemeDriven = true;
      voiced = false;
      startLoop();
      return controller;
    }
    function gesture(name, opts = {}) {
      const aliases = {
        bigWave: "greet", wave: "greet", hello: "greet", think: "nod", pointLeft: "nod", pointRight: "nod",
        groove: "dance", discoPoint: "dance", stepTouch: "dance", professional: "dance", danceRoutine: "dance", jump: "celebrate", combine: "celebrate", celebrate: "celebrate",
        laugh: "celebrate", stretch: "greet", shrug: "confused", peek: "nod", shake: "confused", typing: "nod"
      };
      const kind = aliases[name] || name;
      if (!["greet", "nod", "dance", "celebrate", "confused"].includes(kind)) return Promise.reject(new TypeError(`Unknown avatar gesture: ${String(name)}.`));
      if (opts.duration !== undefined && (!Number.isFinite(opts.duration) || opts.duration <= 0)) return Promise.reject(new TypeError("Avatar gesture duration must be positive."));
      if (reduced) {
        setState(kind === "greet" ? "greeting" : kind === "dance" ? "dancing" : kind === "celebrate" ? "celebrating" : kind === "confused" ? "confused" : state);
        return Promise.resolve();
      }
      if (kind === "confused") {
        setState("confused", { duration: opts.duration || 1000 });
      } else if (kind === "greet" || kind === "dance" || kind === "celebrate") {
        const target = kind === "greet" ? "greeting" : kind === "dance" ? "dancing" : "celebrating";
        setState(target, { duration: opts.duration });
      } else {
        clearAction();
        scheduleAction({ kind: "nod", start: clock, duration: (opts.duration || 700) / 1000, state });
        startLoop();
      }
      return new Promise((resolve) => { if (action) action.resolve = resolve; else resolve(); });
    }
    function lookAt(x, y) {
      if (x == null || y == null) return setAttention(null);
      const rect = mount.getBoundingClientRect();
      return setAttention({
        x: ((x - (rect.left + rect.width / 2)) / Math.max(1, rect.width / 2)),
        y: ((y - (rect.top + rect.height / 2)) / Math.max(1, rect.height / 2))
      });
    }
    function stopGesture() { clearAction(); startLoop(); return controller; }
    function onVisibility() { hidden = document.hidden; if (hidden) stopLoop(); else startLoop(); }
    addListener(document, "visibilitychange", onVisibility);
    const observer = typeof IntersectionObserver === "function" ? new IntersectionObserver(([entry]) => {
      outOfView = !entry.isIntersecting;
      if (outOfView) stopLoop(); else startLoop();
    }, { threshold: .01 }) : null;
    observer?.observe(mount);
    if (options.followPointer) {
      addListener(mount, "pointermove", (event) => {
        const rect = mount.getBoundingClientRect();
        setAttention({ x: ((event.clientX - rect.left) / rect.width - .5) * .8, y: ((event.clientY - rect.top) / rect.height - .5) * .7 });
      });
      addListener(mount, "pointerleave", () => setAttention(null));
    }
    const controller = {
      get state() { return state; },
      get root() { return { querySelector: (selector) => selector === ".unis-stage" ? null : mount.querySelector(selector) }; },
      setState,
      setMood,
      setEmotion: setMood,
      setAmplitude,
      setSpeechFeatures,
      setViseme,
      stopSpeaking() { return setAmplitude(0); },
      setAttention,
      lookAt,
      gesture,
      stopGesture,
      pause() { paused = true; svg.dataset.paused = "true"; stopLoop(); return controller; },
      resume() { paused = false; delete svg.dataset.paused; startLoop(); return controller; },
      reset() { clearAction(); currentNeutral(); return controller; },
      destroy() {
        destroyed = true;
        stopLoop();
        clearAction();
        observer?.disconnect();
        listeners.forEach(([target, name, handler]) => target.removeEventListener(name, handler));
        listeners.length = 0;
        delete svg.dataset.avatarState;
        delete svg.dataset.paused;
        svg.remove();
      }
    };
    function currentNeutral() {
      state = "idle"; mood = { name: "neutral", intensity: 0 };
      attention = { x: 0, y: 0 }; amplitude = 0; voiced = false; targetMouth = [...VISEMES.rest];
      el.body.removeAttribute("transform"); el.rear.removeAttribute("transform"); el.front.removeAttribute("transform"); el.head.removeAttribute("transform");
      el.pupilL.removeAttribute("transform"); el.pupilR.removeAttribute("transform");
      svg.dataset.avatarState = "idle"; svg.removeAttribute("data-paused"); paused = false;
      el._pose = [...POSES.idle]; startLoop();
    }
    svg.dataset.avatarState = state;
    el._pose = [...POSES.idle];
    startLoop();
    return controller;
  }

  root.UNISConversationalAvatar = Object.freeze({ create });
})(window);
