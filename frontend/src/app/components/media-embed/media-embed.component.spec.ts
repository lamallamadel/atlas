import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { embeddableTour, embeddableVideo } from '../../utils/embeds';
import { MediaEmbedComponent } from './media-embed.component';

describe('embeds', () => {
  it('turns YouTube and Vimeo links into their embed address', () => {
    expect(embeddableVideo('https://www.youtube.com/watch?v=abc12345')).toBe('https://www.youtube-nocookie.com/embed/abc12345');
    expect(embeddableVideo('https://youtu.be/abc12345')).toBe('https://www.youtube-nocookie.com/embed/abc12345');
    expect(embeddableVideo('https://vimeo.com/123456')).toBe('https://player.vimeo.com/video/123456');
  });
  it('refuses other hosts, http and 3D hosts as a video', () => {
    expect(embeddableVideo('https://evil.example.com/v')).toBeNull();
    expect(embeddableVideo('http://www.youtube.com/watch?v=abc12345')).toBeNull();
    expect(embeddableVideo('https://my.matterport.com/show/?m=x')).toBeNull();
    expect(embeddableVideo('https://www.youtube.com/watch?v="><script>')).toBeNull();
    expect(embeddableTour('https://evil.example.com/t')).toBeNull();
    expect(embeddableTour('https://my.matterport.com/show/?m=x')).toContain('matterport.com');
  });
});

describe('MediaEmbedComponent', () => {
  function render(url: string, kind: 'video' | 'tour') {
    const f = TestBed.createComponent(MediaEmbedComponent);
    f.componentRef.setInput('url', url);
    f.componentRef.setInput('kind', kind);
    f.componentRef.setInput('title', 'Vidéo de l’annonce');
    f.detectChanges();
    return f.nativeElement as HTMLElement;
  }
  it('shows an iframe only for an accepted link', () => {
    const ok = render('https://www.youtube.com/watch?v=abc12345', 'video');
    const frame = ok.querySelector('iframe')!;
    expect(frame.getAttribute('src')).toContain('youtube-nocookie.com/embed/abc12345');
    expect(frame.getAttribute('title')).toBe('Vidéo de l’annonce');
    expect(frame.getAttribute('loading')).toBe('lazy');
    expect(render('https://evil.example.com/x', 'video').querySelector('iframe')).toBeNull();
  });
});
