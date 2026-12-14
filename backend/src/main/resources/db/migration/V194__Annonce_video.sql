-- Vidéo de l'annonce (lot 5) : lien YouTube ou Vimeo. La visite 3D utilise virtual_tour_url (V147).
ALTER TABLE annonce ADD COLUMN video_url VARCHAR(1000);
