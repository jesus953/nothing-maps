package com.nothingmaps.core.domain.place

import com.nothingmaps.core.model.PoiCategory

/**
 * Traducción de etiquetas OSM (`key=value`) a [PoiCategory] y a su nombre en español. Solo datos de OpenStreetMap
 * (decisión del cliente: nada de Foursquare/Google/Overture). Lo comparten Photon (búsqueda), la ficha (etiquetas
 * del elemento) y el mapa (los `class`/`subclass` de OpenMapTiles salen de estas mismas etiquetas).
 */
object OsmPoi {

    /** Claves OSM que Photon devuelve para lugares «con nombre» que se tratan como POI. */
    val POI_KEYS: Set<String> = setOf(
        "amenity", "shop", "tourism", "leisure", "historic", "craft", "office", "healthcare", "natural", "man_made",
    )

    private val MAN_MADE_POIS = setOf(
        "lighthouse", "windmill", "watermill", "water_tower", "obelisk", "tower", "observatory", "works",
    )

    /** `man_made=*` solo cuenta si es un hito (faro, molino…): la clave entera trae embarcaderos, tuberías, etc. */
    fun isPoi(key: String?, value: String?): Boolean = when (key) {
        null -> false
        "man_made" -> value in MAN_MADE_POIS
        else -> key in POI_KEYS
    }

    fun categoryFor(key: String?, value: String?): PoiCategory = when (key) {
        "historic" -> when (value) {
            "castle", "fort", "fortress", "citywalls", "city_gate" -> PoiCategory.CASTILLO
            "church", "monastery", "chapel" -> PoiCategory.IGLESIA
            else -> PoiCategory.MONUMENTO
        }
        "building" -> when (value) {
            "castle" -> PoiCategory.CASTILLO
            "church", "chapel", "cathedral", "monastery", "mosque", "synagogue", "temple", "shrine" -> PoiCategory.IGLESIA
            "hotel" -> PoiCategory.HOTEL
            "supermarket" -> PoiCategory.SUPER
            else -> PoiCategory.OTRO
        }
        "amenity" -> amenityCategory(value)
        "shop" -> shopCategory(value)
        "tourism" -> when (value) {
            "museum", "gallery" -> PoiCategory.MUSEO
            "viewpoint" -> PoiCategory.MIRADOR
            "hotel", "hostel", "guest_house", "motel", "apartment", "chalet", "camp_site", "caravan_site", "alpine_hut" -> PoiCategory.HOTEL
            "attraction", "artwork" -> PoiCategory.MONUMENTO
            "zoo", "aquarium", "theme_park" -> PoiCategory.PARQUE
            else -> PoiCategory.OTRO
        }
        "leisure" -> when (value) {
            "park", "garden", "playground", "nature_reserve", "dog_park" -> PoiCategory.PARQUE
            "beach_resort" -> PoiCategory.PLAYA
            else -> PoiCategory.OTRO
        }
        "natural" -> if (value == "beach") PoiCategory.PLAYA else PoiCategory.OTRO
        "man_made" -> if (value in MAN_MADE_POIS) PoiCategory.MONUMENTO else PoiCategory.OTRO
        "healthcare" -> PoiCategory.SALUD
        "highway" -> if (value == "bus_stop") PoiCategory.BUS else PoiCategory.OTRO
        "office" -> PoiCategory.OTRO
        else -> PoiCategory.OTRO
    }

    private fun amenityCategory(value: String?): PoiCategory = when (value) {
        "parking", "bicycle_parking", "motorcycle_parking" -> PoiCategory.PARKING
        "place_of_worship" -> PoiCategory.IGLESIA
        "townhall", "community_centre", "courthouse" -> PoiCategory.AYUNTAMIENTO
        "cafe", "ice_cream" -> PoiCategory.CAFE
        "marketplace" -> PoiCategory.MERCADO
        "pharmacy" -> PoiCategory.FARMACIA
        "fuel", "charging_station" -> PoiCategory.GASOLINERA
        "bus_station" -> PoiCategory.BUS
        "hospital", "clinic", "doctors", "dentist", "veterinary" -> PoiCategory.SALUD
        "restaurant", "fast_food", "food_court" -> PoiCategory.RESTAURANTE
        "bar", "pub", "biergarten", "nightclub" -> PoiCategory.BAR
        "bank", "atm" -> PoiCategory.BANCO
        "school", "kindergarten", "college", "university" -> PoiCategory.COLEGIO
        "theatre", "arts_centre", "library" -> PoiCategory.MUSEO
        else -> PoiCategory.OTRO
    }

    private fun shopCategory(value: String?): PoiCategory = when (value) {
        "supermarket", "convenience", "greengrocer", "grocery", "deli", "butcher", "seafood", "farm", "health_food" -> PoiCategory.SUPER
        "mall", "department_store" -> PoiCategory.MERCADO
        null -> PoiCategory.OTRO
        else -> PoiCategory.TIENDA
    }

    /** Etiqueta de categoría en español para un `key=value` (sin Android: para la lista de Buscar y la ficha). */
    fun labelFor(key: String?, value: String?, fallback: PoiCategory = categoryFor(key, value)): String {
        val specific = if (key != null && value != null) LABELS["$key=$value"] else null
        return specific ?: defaultLabel(fallback)
    }

    /** Nombre en español de una categoría cuando no hay etiqueta más precisa. */
    fun defaultLabel(category: PoiCategory): String = when (category) {
        PoiCategory.CASTILLO -> "Castillo"
        PoiCategory.PARKING -> "Aparcamiento"
        PoiCategory.IGLESIA -> "Iglesia"
        PoiCategory.AYUNTAMIENTO -> "Ayuntamiento"
        PoiCategory.MUSEO -> "Museo"
        PoiCategory.CAFE -> "Café"
        PoiCategory.MERCADO -> "Mercado"
        PoiCategory.FARMACIA -> "Farmacia"
        PoiCategory.GASOLINERA -> "Gasolinera"
        PoiCategory.BUS -> "Autobús"
        PoiCategory.SALUD -> "Salud"
        PoiCategory.PLAYA -> "Playa"
        PoiCategory.RESTAURANTE -> "Restaurante"
        PoiCategory.SUPER -> "Súper"
        PoiCategory.COLEGIO -> "Colegio"
        PoiCategory.MIRADOR -> "Mirador"
        PoiCategory.PARQUE -> "Parque"
        PoiCategory.BAR -> "Bar"
        PoiCategory.TIENDA -> "Tienda"
        PoiCategory.BANCO -> "Banco"
        PoiCategory.HOTEL -> "Alojamiento"
        PoiCategory.MONUMENTO -> "Monumento"
        PoiCategory.OTRO -> "Lugar"
    }

    private val LABELS: Map<String, String> = mapOf(
        // Restauración y copas
        "amenity=restaurant" to "Restaurante",
        "amenity=fast_food" to "Comida rápida",
        "amenity=food_court" to "Zona de restauración",
        "amenity=cafe" to "Cafetería",
        "amenity=bar" to "Bar",
        "amenity=pub" to "Pub",
        "amenity=biergarten" to "Cervecería al aire libre",
        "amenity=nightclub" to "Discoteca",
        "amenity=ice_cream" to "Heladería",
        // Servicios y finanzas
        "amenity=bank" to "Banco",
        "amenity=atm" to "Cajero automático",
        "amenity=pharmacy" to "Farmacia",
        "amenity=post_office" to "Correos",
        "amenity=post_box" to "Buzón",
        "amenity=police" to "Policía",
        "amenity=fire_station" to "Bomberos",
        "amenity=toilets" to "Aseos",
        "amenity=drinking_water" to "Fuente de agua",
        "amenity=fuel" to "Gasolinera",
        "amenity=charging_station" to "Punto de recarga",
        "amenity=car_wash" to "Lavadero de coches",
        "amenity=car_rental" to "Alquiler de coches",
        "amenity=bicycle_rental" to "Alquiler de bicicletas",
        "amenity=taxi" to "Parada de taxis",
        "amenity=bus_station" to "Estación de autobuses",
        "amenity=parking" to "Aparcamiento",
        "amenity=marketplace" to "Mercado",
        "amenity=townhall" to "Ayuntamiento",
        "amenity=community_centre" to "Centro social",
        "amenity=courthouse" to "Juzgado",
        "amenity=library" to "Biblioteca",
        "amenity=theatre" to "Teatro",
        "amenity=cinema" to "Cine",
        "amenity=arts_centre" to "Centro de arte",
        "amenity=place_of_worship" to "Iglesia",
        "amenity=school" to "Colegio",
        "amenity=kindergarten" to "Guardería",
        "amenity=college" to "Instituto",
        "amenity=university" to "Universidad",
        "amenity=hospital" to "Hospital",
        "amenity=clinic" to "Clínica",
        "amenity=doctors" to "Médico",
        "amenity=dentist" to "Dentista",
        "amenity=veterinary" to "Veterinario",
        // Tiendas
        "shop=supermarket" to "Supermercado",
        "shop=convenience" to "Tienda de alimentación",
        "shop=greengrocer" to "Frutería",
        "shop=grocery" to "Tienda de comestibles",
        "shop=deli" to "Charcutería",
        "shop=butcher" to "Carnicería",
        "shop=seafood" to "Pescadería",
        "shop=bakery" to "Panadería",
        "shop=pastry" to "Pastelería",
        "shop=confectionery" to "Confitería",
        "shop=chocolate" to "Chocolatería",
        "shop=coffee" to "Tienda de café",
        "shop=alcohol" to "Licorería",
        "shop=beverages" to "Bebidas",
        "shop=wine" to "Vinoteca",
        "shop=clothes" to "Tienda de ropa",
        "shop=shoes" to "Zapatería",
        "shop=bag" to "Tienda de bolsos",
        "shop=boutique" to "Boutique",
        "shop=jewelry" to "Joyería",
        "shop=watches" to "Relojería",
        "shop=hairdresser" to "Peluquería",
        "shop=beauty" to "Centro de estética",
        "shop=cosmetics" to "Perfumería y cosmética",
        "shop=perfumery" to "Perfumería",
        "shop=optician" to "Óptica",
        "shop=hearing_aids" to "Audífonos",
        "shop=chemist" to "Droguería",
        "shop=hardware" to "Ferretería",
        "shop=doityourself" to "Bricolaje",
        "shop=paint" to "Pinturas",
        "shop=electronics" to "Electrónica",
        "shop=computer" to "Informática",
        "shop=mobile_phone" to "Tienda de móviles",
        "shop=telecommunication" to "Telecomunicaciones",
        "shop=copyshop" to "Copistería",
        "shop=stationery" to "Papelería",
        "shop=books" to "Librería",
        "shop=newsagent" to "Kiosco de prensa",
        "shop=kiosk" to "Kiosco",
        "shop=tobacco" to "Estanco",
        "shop=florist" to "Floristería",
        "shop=garden_centre" to "Vivero",
        "shop=pet" to "Tienda de mascotas",
        "shop=toys" to "Juguetería",
        "shop=gift" to "Tienda de regalos",
        "shop=furniture" to "Tienda de muebles",
        "shop=interior_decoration" to "Decoración",
        "shop=bed" to "Colchonería",
        "shop=carpet" to "Alfombras",
        "shop=fabric" to "Telas",
        "shop=tailor" to "Sastrería",
        "shop=sports" to "Tienda de deportes",
        "shop=outdoor" to "Tienda de montaña",
        "shop=bicycle" to "Tienda de bicicletas",
        "shop=motorcycle" to "Tienda de motos",
        "shop=car" to "Concesionario",
        "shop=car_repair" to "Taller mecánico",
        "shop=car_parts" to "Recambios",
        "shop=tyres" to "Neumáticos",
        "shop=laundry" to "Lavandería",
        "shop=dry_cleaning" to "Tintorería",
        "shop=travel_agency" to "Agencia de viajes",
        "shop=ticket" to "Venta de entradas",
        "shop=tattoo" to "Estudio de tatuajes",
        "shop=massage" to "Masajes",
        "shop=photo" to "Fotografía",
        "shop=second_hand" to "Segunda mano",
        "shop=antiques" to "Antigüedades",
        "shop=charity" to "Tienda solidaria",
        "shop=variety_store" to "Todo a cien",
        "shop=general" to "Tienda general",
        "shop=mall" to "Centro comercial",
        "shop=department_store" to "Grandes almacenes",
        "shop=locksmith" to "Cerrajería",
        "shop=video_games" to "Videojuegos",
        "shop=music" to "Tienda de música",
        "shop=musical_instrument" to "Instrumentos musicales",
        "shop=art" to "Tienda de arte",
        "shop=craft" to "Manualidades",
        "shop=wholesale" to "Mayorista",
        "shop=frozen_food" to "Congelados",
        "shop=health_food" to "Herbolario",
        "shop=farm" to "Tienda de granja",
        // Oficinas
        "office=telecommunication" to "Oficina de telecomunicaciones",
        "office=estate_agent" to "Inmobiliaria",
        "office=insurance" to "Seguros",
        "office=lawyer" to "Abogado",
        "office=notary" to "Notaría",
        "office=accountant" to "Asesoría",
        "office=tax_advisor" to "Asesoría fiscal",
        "office=financial" to "Servicios financieros",
        "office=travel_agent" to "Agencia de viajes",
        "office=government" to "Administración pública",
        "office=company" to "Empresa",
        "office=architect" to "Arquitecto",
        "office=employment_agency" to "Agencia de empleo",
        "office=association" to "Asociación",
        "office=ngo" to "ONG",
        "office=courier" to "Mensajería",
        "office=coworking" to "Coworking",
        // Alojamiento y turismo
        "tourism=hotel" to "Hotel",
        "tourism=hostel" to "Albergue",
        "tourism=guest_house" to "Casa de huéspedes",
        "tourism=motel" to "Motel",
        "tourism=apartment" to "Apartamento turístico",
        "tourism=chalet" to "Chalet",
        "tourism=camp_site" to "Camping",
        "tourism=caravan_site" to "Área de caravanas",
        "tourism=alpine_hut" to "Refugio",
        "tourism=museum" to "Museo",
        "tourism=gallery" to "Galería de arte",
        "tourism=viewpoint" to "Mirador",
        "tourism=attraction" to "Atracción turística",
        "tourism=artwork" to "Obra de arte",
        "tourism=information" to "Información turística",
        "tourism=zoo" to "Zoo",
        "tourism=aquarium" to "Acuario",
        "tourism=theme_park" to "Parque temático",
        // Patrimonio
        "historic=castle" to "Castillo",
        "historic=fort" to "Fuerte",
        "historic=fortress" to "Fortaleza",
        "historic=monument" to "Monumento",
        "historic=memorial" to "Memorial",
        "historic=ruins" to "Ruinas",
        "historic=archaeological_site" to "Yacimiento arqueológico",
        "historic=wayside_cross" to "Cruz de camino",
        "historic=wayside_shrine" to "Capilla de camino",
        "historic=church" to "Iglesia",
        "historic=monastery" to "Monasterio",
        "historic=chapel" to "Ermita",
        "historic=tower" to "Torre histórica",
        "historic=city_gate" to "Puerta de la ciudad",
        "historic=citywalls" to "Muralla",
        "historic=manor" to "Casa señorial",
        "historic=tomb" to "Tumba",
        "historic=aqueduct" to "Acueducto",
        "historic=bridge" to "Puente histórico",
        "historic=building" to "Edificio histórico",
        "man_made=lighthouse" to "Faro",
        "man_made=windmill" to "Molino de viento",
        "man_made=watermill" to "Molino de agua",
        "man_made=water_tower" to "Depósito de agua",
        "man_made=tower" to "Torre",
        "man_made=obelisk" to "Obelisco",
        "building=church" to "Iglesia",
        "building=chapel" to "Ermita",
        "building=cathedral" to "Catedral",
        "building=monastery" to "Monasterio",
        "building=mosque" to "Mezquita",
        "building=synagogue" to "Sinagoga",
        "building=castle" to "Castillo",
        // Ocio y naturaleza
        "leisure=park" to "Parque",
        "leisure=garden" to "Jardín",
        "leisure=playground" to "Zona de juegos",
        "leisure=dog_park" to "Parque canino",
        "leisure=nature_reserve" to "Reserva natural",
        "leisure=beach_resort" to "Playa",
        "leisure=sports_centre" to "Polideportivo",
        "leisure=fitness_centre" to "Gimnasio",
        "leisure=swimming_pool" to "Piscina",
        "leisure=pitch" to "Pista deportiva",
        "leisure=golf_course" to "Campo de golf",
        "leisure=marina" to "Puerto deportivo",
        "leisure=stadium" to "Estadio",
        "natural=beach" to "Playa",
        "natural=peak" to "Pico",
        "natural=spring" to "Manantial",
        "natural=cave_entrance" to "Cueva",
        "natural=cliff" to "Acantilado",
        "natural=bay" to "Bahía",
        "natural=cape" to "Cabo",
        "natural=hot_spring" to "Aguas termales",
        "highway=bus_stop" to "Parada de autobús",
        "railway=station" to "Estación de tren",
        "healthcare=pharmacy" to "Farmacia",
        "healthcare=hospital" to "Hospital",
        "healthcare=clinic" to "Clínica",
        "healthcare=doctor" to "Médico",
        "healthcare=dentist" to "Dentista",
        "healthcare=physiotherapist" to "Fisioterapeuta",
        "craft=carpenter" to "Carpintería",
        "craft=electrician" to "Electricista",
        "craft=plumber" to "Fontanero",
        "craft=shoemaker" to "Zapatero",
        "craft=brewery" to "Cervecería artesanal",
        "craft=winery" to "Bodega",
    )
}
