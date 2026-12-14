/** Liens intégrables (visite 3D, vidéo) : mêmes hôtes que le serveur (`neuf/VirtualTours`). */
const TOUR_HOSTS = ['matterport.com', 'kuula.co', 'momento360.com', 'cloudpano.com', 'youtube.com', 'youtube-nocookie.com', 'youtu.be', 'vimeo.com'];
const VIDEO_HOSTS = ['youtube.com', 'youtube-nocookie.com', 'youtu.be', 'vimeo.com'];

const onHost = (host: string, hosts: string[]) => hosts.some((h) => host === h || host.endsWith('.' + h));

function parse(url: string | null | undefined): URL | null {
  if (!url) return null;
  try {
    const u = new URL(url);
    return u.protocol === 'https:' ? u : null;
  } catch {
    return null;
  }
}

/** Adresse d'intégration d'une vidéo YouTube / Vimeo, ou null. */
function videoEmbed(u: URL): string | null {
  const host = u.hostname.toLowerCase();
  const id = /^[\w-]{1,32}$/;
  if (host === 'youtu.be') {
    const v = u.pathname.slice(1);
    return id.test(v) ? `https://www.youtube-nocookie.com/embed/${v}` : null;
  }
  if (/(^|\.)youtube(-nocookie)?\.com$/.test(host)) {
    const v = u.searchParams.get('v');
    if (u.pathname === '/watch' && v && id.test(v)) return `https://www.youtube-nocookie.com/embed/${v}`;
    const m = /^\/(embed|shorts)\/([\w-]{1,32})$/.exec(u.pathname);
    if (m) return `https://www.youtube-nocookie.com/embed/${m[2]}`;
    return null;
  }
  if (host === 'vimeo.com' && /^\/\d+$/.test(u.pathname)) return `https://player.vimeo.com/video${u.pathname}`;
  if (host === 'player.vimeo.com' && /^\/video\/\d+$/.test(u.pathname)) return u.toString();
  return null;
}

/**
 * Adresse intégrable d'une visite 3D, ou null si elle n'est pas en https sur un hôte accepté.
 * Un lien YouTube/Vimeo devient son adresse d'intégration.
 */
export function embeddableTour(url: string | null | undefined): string | null {
  const u = parse(url);
  if (!u) return null;
  const host = u.hostname.toLowerCase();
  if (!onHost(host, TOUR_HOSTS)) return null;
  if (onHost(host, VIDEO_HOSTS)) return videoEmbed(u) ?? u.toString();
  return u.toString();
}

/** Adresse intégrable de la vidéo d'une annonce (YouTube ou Vimeo seulement), ou null. */
export function embeddableVideo(url: string | null | undefined): string | null {
  const u = parse(url);
  if (!u || !onHost(u.hostname.toLowerCase(), VIDEO_HOSTS)) return null;
  return videoEmbed(u);
}
