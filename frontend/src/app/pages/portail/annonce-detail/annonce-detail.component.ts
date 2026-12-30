import { MediaEmbedComponent } from '../../../components/media-embed/media-embed.component';
import { DsBadgeComponent } from '../../../design-system';
import { Component, OnInit, inject } from '@angular/core';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { PortailService, Listing, REPORT_REASONS, VisitAvailability, telHref, websiteLabel } from '../../../services/portail.service';
import { VisitBookingPanelComponent, visitDateLabel } from './visit-booking-panel.component';
import { VitrineService, PUBLIC_CONTACT_CONSENT_TEXT, publicLeadErrorMessage } from '../../../services/vitrine.service';
import { FormsModule } from '@angular/forms';
import { DatePipe } from '@angular/common';
import { ListingMapComponent } from '../../../components/listing-map/listing-map.component';
import { featureLabel } from '../../../utils/annonce-referentials';
import { PortalAssistantComponent } from '../assistant/portal-assistant.component';

@Component({
    selector: 'app-annonce-detail',
    templateUrl: './annonce-detail.component.html',
    styleUrls: ['./annonce-detail.component.scss'],
    imports: [RouterLink, FormsModule, DatePipe, DsBadgeComponent, TranslatePipe, VisitBookingPanelComponent, ListingMapComponent, MediaEmbedComponent, PortalAssistantComponent]
})
export class AnnonceDetailComponent implements OnInit {
  private readonly i18n = inject(PortalI18nService);
  num(n: number): string { return this.i18n.num(n); }


  listing: Listing | null = null;
  similarListings: Listing[] = [];
  galleryIndex = 0;
  leadModalOpen = false;
  leadModalType: 'visite' | 'message' = 'visite';
  /** Créneaux réservables en ligne, quand l'agence les ouvre. */
  visitAvailability: VisitAvailability | null = null;
  /** Le visiteur préfère proposer ses disponibilités plutôt que choisir un créneau. */
  visitRequestMode = false;
  reportModalOpen = false;
  leadSubmitted = false;
  leadSending = false;
  leadError = '';
  readonly consentText = PUBLIC_CONTACT_CONSENT_TEXT;
  reportSubmitted = false;
  leadForm = { nom: '', tel: '', email: '', message: '', consent: false };
  reportForm = { motif: '', commentaire: '', email: '' };
  reportSending = false;
  reportError = '';
  readonly reportReasons = REPORT_REASONS;

  constructor(
    public portailService: PortailService,
    private route: ActivatedRoute,
    private router: Router,
    private vitrineService: VitrineService
  ) {}

  ngOnInit(): void {
    this.route.params.subscribe(params => {
      this.portailService.getListingById(params['id']).subscribe({
        next: (res) => {
          // Annonce d'un particulier passée en exclusivité à une agence : le serveur redirige
          // vers l'annonce de l'agence ; l'adresse de la page suit.
          if (res.id !== String(params['id'])) {
            this.router.navigate(['/annonces', res.id], { replaceUrl: true });
          }
          this.listing = res;
          this.galleryIndex = 0;
          this.loadVisitSlots();
          
          // Load similar listings
          this.portailService.searchAnnonces({
            tx: this.listing.tx, ville: this.listing.city, prixMin: null, prixMax: null,
            surfMin: null, surfMax: null, pieces: 0, sort: 'recent', page: 1
          }).subscribe(sim => {
             this.similarListings = sim.content.filter(l => l.id !== this.listing?.id).slice(0, 4);
          });
        },
        error: () => this.router.navigate(['/'])
      });
    });
  }

  featureLabel = featureLabel;

  get currentImage(): string {
    if (!this.listing || !this.listing.imgs || this.listing.imgs.length === 0) 
        return 'https://images.unsplash.com/photo-1600596542815-ffad4c1539a9?w=800&q=80';
    return this.listing.imgs[this.galleryIndex];
  }

  get images(): string[] {
    if (!this.listing || !this.listing.imgs || this.listing.imgs.length === 0) {
        return ['https://images.unsplash.com/photo-1600596542815-ffad4c1539a9?w=800&q=80'];
    }
    return this.listing.imgs;
  }

  galleryPrev(): void { if (this.listing) this.galleryIndex = (this.galleryIndex - 1 + this.images.length) % this.images.length; }
  galleryNext(): void { if (this.listing) this.galleryIndex = (this.galleryIndex + 1) % this.images.length; }
  setGalleryIndex(i: number): void { this.galleryIndex = i; }

  get canBookOnline(): boolean { return !!this.visitAvailability?.enabled; }

  /** « samedi 5 décembre à 10:00 » : premier créneau libre, sous le bouton. */
  get firstSlotLabel(): string {
    const first = this.visitAvailability?.days[0];
    if (!first?.times.length) return '';
    return visitDateLabel(`${first.date}T${first.times[0]}`, this.i18n.lang(), {
      weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit',
    }).replace(/^./, c => c.toLocaleLowerCase('fr-FR'));
  }

  /** Disponibilités de l'agence ; sans réponse, la demande classique reste proposée. */
  loadVisitSlots(): void {
    const id = this.listing?.id;
    if (!id) return;
    this.portailService.visitSlots(id).subscribe({
      next: a => this.visitAvailability = a,
      error: () => this.visitAvailability = null,
    });
  }

  openLeadModal(type: 'visite' | 'message'): void { this.leadModalType = type; this.leadModalOpen = true; this.leadSubmitted = false; this.leadError = ''; this.visitRequestMode = false; }
  closeLeadModal(): void { this.leadModalOpen = false; }

  submitLead(): void {
    if (!this.leadForm.nom || (!this.leadForm.tel && !this.leadForm.email) || !this.leadForm.consent || this.leadSending) return;
    this.leadSending = true;
    this.leadError = '';
    // Le serveur enregistre la demande dans l'agence de l'annonce (jamais celle du navigateur).
    this.vitrineService.submitPublicLead({
      annonceId: this.listing?.id ? Number(this.listing.id) : null,
      requestType: this.leadModalType === 'visite' ? 'VISIT' : 'INFO',
      name: this.leadForm.nom,
      phone: this.leadForm.tel || null,
      email: this.leadForm.email || null,
      message: this.leadForm.message || null,
      consent: this.leadForm.consent
    }).subscribe({
      next: () => {
        this.leadSending = false;
        this.leadSubmitted = true;
      },
      error: (err) => {
        this.leadSending = false;
        this.leadError = publicLeadErrorMessage(err);
      }
    });
  }

  openReportModal(): void {
    this.reportModalOpen = true;
    this.reportSubmitted = false;
    this.reportError = '';
    this.reportForm = { motif: '', commentaire: '', email: '' };
  }
  closeReportModal(): void { this.reportModalOpen = false; }

  submitReport(): void {
    if (!this.reportForm.motif || !this.listing || this.reportSending) return;
    this.reportSending = true;
    this.reportError = '';
    this.portailService.reportListing(this.listing.id, {
      reasonCode: this.reportForm.motif,
      comment: this.reportForm.commentaire || null,
      email: this.reportForm.email || null,
    }).subscribe({
      next: () => { this.reportSending = false; this.reportSubmitted = true; },
      error: (err) => { this.reportSending = false; this.reportError = publicLeadErrorMessage(err); },
    });
  }

  openWhatsApp(): void {
    if (!this.listing) return;
    const msg = encodeURIComponent(`Bonjour, je suis intéressé(e) par l'annonce : ${this.listing.title}`);
    window.open(`https://wa.me/?text=${msg}`, '_blank');
  }

  tel(phone: string): string { return telHref(phone); }
  siteLabel(url: string): string { return websiteLabel(url); }

  formatPrice(p: number, tx: 'vente' | 'location'): string { return this.portailService.formatPrice(p, tx); }
  navigateToDetail(l: Listing): void { this.router.navigate(['/annonces', l.id]); }
}
