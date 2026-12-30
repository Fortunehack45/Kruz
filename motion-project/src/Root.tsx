import React from 'react';
import { Composition } from 'remotion';
import './fonts';
import { Style1BrandReel } from './Style1BrandReel';
import { Style2ElasticMorph } from './Style2ElasticMorph';
import { Style3BezierMacro } from './Style3BezierMacro';
import { Style4MatchCut } from './Style4MatchCut';
import { KruzWaitlistPromo } from './KruzWaitlistPromo';

export const RemotionRoot: React.FC = () => {
  return (
    <>
      <Composition
        id="WaitlistPromoVertical"
        component={KruzWaitlistPromo}
        durationInFrames={630}
        fps={60}
        width={1080}
        height={1920}
      />
      <Composition
        id="WaitlistPromoLandscape"
        component={KruzWaitlistPromo}
        durationInFrames={630}
        fps={60}
        width={1920}
        height={1080}
      />
      <Composition
        id="Style1BrandReel"
        component={Style1BrandReel}
        durationInFrames={720}
        fps={60}
        width={1080}
        height={1080}
      />
      <Composition
        id="Style2ElasticMorph"
        component={Style2ElasticMorph}
        durationInFrames={300}
        fps={60}
        width={1080}
        height={1080}
      />
      <Composition
        id="Style3BezierMacro"
        component={Style3BezierMacro}
        durationInFrames={420}
        fps={60}
        width={1080}
        height={1080}
      />
      <Composition
        id="Style4MatchCut"
        component={Style4MatchCut}
        durationInFrames={420}
        fps={60}
        width={1080}
        height={1920}
      />
    </>
  );
};
