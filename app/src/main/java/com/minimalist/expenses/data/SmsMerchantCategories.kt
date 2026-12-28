package com.minimalist.expenses.data

/**
 * Merchant -> canonical expense category knowledge base (637 entries).
 *
 * GENERATED from Moneyview's `pfm-billers.json` (233 billers + aliases) and the
 * merchant vocabulary implied by `pfm-category.json`, mapped onto THIS app's
 * canonical 9 expense categories (AGENTS.md section 5) -- NOT onto Moneyview's
 * own 92-category list, which is a flat mixed-granularity set placing merchant
 * types (Coffee, Pastries, Disco), payment rails (IMPS, UPI, Cheque) and
 * transaction types (Cash Withdrawal, Split) side by side. Payment rails are
 * not product categories.
 *
 * Keys are uppercased with punctuation/spacing stripped ("BSES Delhi" ->
 * "BSESDELHI"), so lookups run over 1..3 word windows of a body's tokens.
 *
 * Keys are filtered to 5..22 chars containing at least one 4-letter word and no
 * 4+ digit run. The source aliases mix contact numbers into names
 * ("1124321657IDEACELLULARBDSBIPG"), which would otherwise become 1400+
 * unreachable entries. Shorter utility acronyms are excluded because they
 * collide with ordinary English words.
 *
 * Held as chunked string constants parsed lazily: a 637-entry `mapOf`
 * compiles to one enormous static initialiser, and a single blob exceeds the
 * 65535-byte JVM string-constant limit.
 *
 * Entries with no honest home in a spend taxonomy (loan, EMI, SIP, RD, mutual
 * fund) map to Other rather than being force-fit into a spend bucket.
 */
internal object SmsMerchantCategories {

    private val BLOB: String =
        """ACTFIBERNET	Bills & Utilities
ACTGRP	Bills & Utilities
ADANIELECTRICITY	Bills & Utilities
ADANIPOWER	Bills & Utilities
AEGON	Bills & Utilities
AIRCONNECTINTERNET	Bills & Utilities
AIRTICKET	Transport
AJMERVIDYUT	Bills & Utilities
ALLAHABADBANKEMI	Other
ALLAHABADLOANEMI	Other
AMEXCORPCARD	Transfers
AMEXCORPORATECARD	Transfers
AMEXCREDITCARD	Transfers
AMEXEPAYBSESPG	Bills & Utilities
AMEXEPAYBSESSI	Bills & Utilities
AMEXEPAYCESCPG	Bills & Utilities
AMEXEPAYCESCSI	Bills & Utilities
AMEXEPAYIDEASI	Bills & Utilities
ANDHRABANKEMI	Other
ANDHRACREDITCARD	Transfers
ANDHRAEMI	Other
APDCL	Bills & Utilities
APEPDCL	Bills & Utilities
APSPDCL	Bills & Utilities
ASIANET	Bills & Utilities
ASIANETBROADBAND	Bills & Utilities
ASIANETSATELLI	Bills & Utilities
AUEMI	Other
AULOANEMI	Other
AUSMALLFINANCEEMI	Other
AUTORICK	Transport
AUTORICKSHAW	Transport
AVIVA	Bills & Utilities
AVIVAINDIA	Bills & Utilities
AVIVALIFEVISABILLPA	Bills & Utilities
AVVNL	Bills & Utilities
AXISBANKCREDITCARD	Transfers
AXISCREDITCARD	Transfers
AXISLOANEMI	Other
AXISMUTUALFUND	Other
BAJAJEMI	Other
BAJAJFINANCELOANEMI	Other
BAJAJLOANEMI	Other
BAKERY	Food & Drink
BANGALOREATBESCOM	Bills & Utilities
BANGALOREELECTRICITY	Bills & Utilities
BANGALOREONEBESCOMBA	Bills & Utilities
BANKOFBARODACREDITCARD	Transfers
BANKOFINDIACREDITCARD	Transfers
BARBER	Bills & Utilities
BARISTA	Food & Drink
BEAMTELECOMCCAVENU	Bills & Utilities
BEAUTY	Bills & Utilities
BESCOM	Bills & Utilities
BESCOMBANGALORE	Bills & Utilities
BESCOMBANGALOREBILL	Bills & Utilities
BESCOMBD	Bills & Utilities
BESCOMBILLDESK	Bills & Utilities
BESCOMBILLDESKMU	Bills & Utilities
BESCOMBILLDESKMUMB	Bills & Utilities
BESCOMC1	Bills & Utilities
BESCOMC2	Bills & Utilities
BESCOME1	Bills & Utilities
BESCOME4	Bills & Utilities
BESCOME4WHITEFIELD	Bills & Utilities
BESCOME5	Bills & Utilities
BESCOME8	Bills & Utilities
BESCOMHOME	Bills & Utilities
BESCOMMU	Bills & Utilities
BESCOMN1	Bills & Utilities
BESCOMPAYMENT	Bills & Utilities
BESCOMPYMTBIL05ESK	Bills & Utilities
BESCOMPYMTBILLDE	Bills & Utilities
BESCOMRL	Bills & Utilities
BESCOMS11	Bills & Utilities
BESCOMS8	Bills & Utilities
BESCOMS9	Bills & Utilities
BESCOMSHOP	Bills & Utilities
BESCOMVISA	Bills & Utilities
BESCOMW5	Bills & Utilities
BESTUNDERTAKING	Bills & Utilities
BHARTIAXA	Bills & Utilities
BHARTIAXALIFEINSURANCE	Bills & Utilities
BIJLI	Bills & Utilities
BILLDESKBSES	Bills & Utilities
BILLDESKIDEA	Bills & Utilities
BILLDESKIDEACEL	Bills & Utilities
BILLDESKMCLICKBESCOMBI	Bills & Utilities
BIRLAMUTUALFUND	Other
BIRLASUNLIFEMUTUALFUND	Other
BLUEDART	Other
BLUSMART	Transport
BOBCREDITCARD	Transfers
BOBEMI	Other
BOICREDITCARD	Transfers
BOMBAYELECTRICSUPPLY	Bills & Utilities
BOMLOANEMI	Other
BOOKSTORE	Shopping
BREAKFAST	Food & Drink
BROADBAND	Bills & Utilities
BSESDELHI	Bills & Utilities
BSESDELHIBILL05SK	Bills & Utilities
BSESDELHIBILLDESK	Bills & Utilities
BSESRAJDHANIBILL	Bills & Utilities
BSESRAJDHANIBILLDESK	Bills & Utilities
BSESRAJDHANIBSESRAJDHA	Bills & Utilities
BSESRELIANCEENERGY	Bills & Utilities
BSESRVISABILL	Bills & Utilities
BSESRVISABILLPA	Bills & Utilities
BSESYAMUNA	Bills & Utilities
BSESYAMUNABDIN	Bills & Utilities
BSESYAMUNABILL	Bills & Utilities
BSESYAMUNABILLDESK	Bills & Utilities
BURGER	Food & Drink
BUSFARE	Transport
BUSTICKET	Transport
CABFARE	Transport
CABLETV	Bills & Utilities
CANARABANKCREDITCARD	Transfers
CANARACREDITCARD	Transfers
CANARALOANEMI	Other
CANFINEMI	Other
CANFINLOANEMI	Other
CANTEEN	Food & Drink
CAPITALFIRST	Other
CAPITALFIRSTEMILOAN	Other
CAPTAL	Other
CARPENTER	Rent & Home
CESCLTDBILL	Bills & Utilities
CESCMYSORE	Bills & Utilities
CESCPYMTB	Bills & Utilities
CESCPYMTBILLDESK	Bills & Utilities
CHAAYOS	Food & Drink
CHARITY	Other
CHEMIST	Health
CHOLAMS	Transport
CITICREDITCARD	Transfers
CITIEMI	Other
CITILOANEMI	Other
CITIMF	Other
CITYUNIONBANK	Other
CITYUNIONLOANEMI	Other
CITYUNIONRD	Other
CLINIC	Health
CLOTHING	Shopping
COFFEE	Food & Drink
COLLEGE	Other
COOKIES	Food & Drink
CORPBANKEMI	Other
CORPORATELOANEMI	Other
CORPORATIONBANK	Transfers
CORPORATIONCREDITCARD	Transfers
CORPORATIONLOANEMI	Other
COURIER	Other
COURSE	Other
COURSERA	Other
CROMA	Shopping
CSPDCL	Bills & Utilities
CULTFIT	Bills & Utilities
DAILYMART	Groceries
DAIRY	Groceries
DCBEMI	Other
DECATHLON	Shopping
DELHIVERY	Other
DENBOOMBAND	Bills & Utilities
DENNET	Bills & Utilities
DENTAL	Health
DEUTSCHECREDITCARD	Transfers
DGVCL	Bills & Utilities
DHABA	Food & Drink
DHANLAXMILOANEMI	Other
DHBVN	Bills & Utilities
DHFLPR	Bills & Utilities
DIAGNOSTIC	Health
DIESEL	Transport
DISHDTH	Bills & Utilities
DOCTOR	Health
DOMBIVLINAGARISAHAKARI	Other
DOMESTIC	Rent & Home
DONATION	Other
DSPBLACKROCKMUTUALFUND	Other
ECOMBESCOMBD	Bills & Utilities
ECOMIDEACELLULARBD	Bills & Utilities
ECOMINDIAIDEASCOMBD	Bills & Utilities
ECOMMTNLMUMBAIBDSBIPG	Bills & Utilities
ECOMTATASKYDTHBDSBIPG	Bills & Utilities
ECSDTPNEWRELIANCEMF	Bills & Utilities
EDUCATION	Other
EKART	Other
ELECTRICIAN	Rent & Home
ELECTRICITY	Bills & Utilities
ELECTRONICS	Shopping
EMILOAN	Other
EXCELLBROADBAND	Bills & Utilities
EXIDE	Bills & Utilities
EXIDELIFEINSURANCE	Bills & Utilities
FASTAG	Transport
FICCLT	Other
FITNESS	Bills & Utilities
FLIGHT	Transport
FORTIS	Health
FRANKLINTEMPLETON	Other
FRUITS	Groceries
FULLERTONINDIA	Other
FURNITURE	Shopping
FUTGEN	Bills & Utilities
FUTUREGENERALI	Bills & Utilities
GARMENT	Shopping
GASBILL	Bills & Utilities
GICHFL	Other
GICHOUSINGFINANCE	Other
GROCERY	Groceries
HATHWAY	Bills & Utilities
HATHWAYINTERNET	Bills & Utilities
HDBFSL	Other
HDFCBANKCREDITCARD	Transfers
HDFCCREDITCARD	Transfers
HDFCDEMAT	Other
HDFCEMI	Other
HDFCLIFE	Bills & Utilities
HDFCLIFEINSURANCE	Bills & Utilities
HDFCLOAN	Other
HDFCLOANEMI	Other
HDFCMF	Other
HDFCMUTUALFUND	Other
HDFCSTANDARDLIFEC	Bills & Utilities
HEROFI	Other
HEROFINCORP	Other
HEROFINCORPLOANEMI	Other
HESCOM	Bills & Utilities
HMWSSB	Bills & Utilities
HOSPITAL	Health
HOTSTAR	Bills & Utilities
HOUSEKEEP	Rent & Home
HOUSING	Rent & Home
HPSEB	Bills & Utilities
HSBCBANKCREDITCARD	Transfers
HSBCCREDITCARD	Transfers
HSBCEMI	Other
ICECREAM	Food & Drink
ICICICREDITCARD	Transfers
ICICIEMI	Other
ICICIHOMELOANEMI	Other
ICICIINSURANCE	Bills & Utilities
ICICILIFETIME	Bills & Utilities
ICICILOANEMI	Other
ICICIPRUDENTIA	Bills & Utilities
ICICIPRUDENTIAL	Bills & Utilities
ICICIPRUDENTIALMF	Other
ICICIPRULIFE	Bills & Utilities
ICICISIP	Other
ICVBPMTNLDOLP	Bills & Utilities
IDBIEMI	Other
IDBIFL	Bills & Utilities
IDBIMUTUAL	Other
IDBIMUTUALFUND	Other
IDBIMUTUALFUNDISIP	Other
IDEACELLBILLDESK	Bills & Utilities
IDEACELLBILLDESKM	Bills & Utilities
IDEACELLBILLIDEACELLB	Bills & Utilities
IDEACELLULARBD	Bills & Utilities
IDEACELLULARBDSBI	Bills & Utilities
IDEACELLULARBDSBIPGIN	Bills & Utilities
IDEACELLULARBDSBIPGIND	Bills & Utilities
IDEACELLULARBILL	Bills & Utilities
IDEACELLULARBILLDES	Bills & Utilities
IDEACELLULARCHANDIGARH	Bills & Utilities
IDEACELLULARL	Bills & Utilities
IDEACELLULARLIMITED	Bills & Utilities
IDEACELLULARLIMITEDBA	Bills & Utilities
IDEACELLULARLTDAMBALA	Bills & Utilities
IDEACELLULARLTDDELHI	Bills & Utilities
IDEACELLULARLTDHY	Bills & Utilities
IDEACELLULARLTDM	Bills & Utilities
IDEACELLULARLTDMU	Bills & Utilities
IDEACELLULARLTDVIZAGIN	Bills & Utilities
IDEACELLULARMOBILE	Bills & Utilities
IDEACELLULARMOBILEBILL	Bills & Utilities
IDEACELLULARNATIONAL	Bills & Utilities
IDEACELLULARPUNJAB	Bills & Utilities
IDEACELLULVASHIIND	Bills & Utilities
IDEADELHIIND	Bills & Utilities
IDEALBEACH	Bills & Utilities
IDEALCOMBINATI	Bills & Utilities
IDEALRECREATIONCLU	Bills & Utilities
IDEAMONEYCCAVENUE	Bills & Utilities
IDEAPAYMENT	Bills & Utilities
IDEAPREPAID	Bills & Utilities
IDEAWIFI	Bills & Utilities
IDFCSIP	Other
IILECSIDEAPAYMENT	Bills & Utilities
INDIABULLS	Other
INDIABULLSEMILOAN	Other
INDIAF	Bills & Utilities
INDIAFIRSTLIFE	Bills & Utilities
INDIAIDEAS	Bills & Utilities
INDIAINFOLINEFINANCE	Other
INDIANBANK	Other
INDIANCREDITCARD	Other
INDIANLOANEMI	Other
INDIANOVERSEASLOANEMI	Other
INDUSCREDITCARD	Transfers
INDUSINDCREDITCARD	Transfers
INDUSINDEMI	Other
INDUSINDLOANEMI	Other
INGEMI	Other
INGRD	Other
INGRDINSTALLMENT	Other
INGVYSYASIP	Other
INSURANCE	Bills & Utilities
IRCTC	Transport
JEWELLERY	Shopping
JEWELRY	Shopping
KARNATAKABANKLOANEMI	Other
KARNATAKALOANEMI	Other
KERALAWATERAUTHORITY	Bills & Utilities
KIRANA	Groceries
KOTAKCREDITCARD	Transfers
KOTAKEMI	Other
KOTAKLIFE	Bills & Utilities
KOTAKLIFEPOLICIES	Bills & Utilities
KOTAKSIP	Other
KVGBLOANEMI	Other
LANDLINE	Bills & Utilities
LENSKART	Shopping
LIBERTYVIDEOCONGENERAL	Transport
LICHFL	Other
LICHOUSINGFINANCE	Other
LTEFTAXSAVINGGROWTH	Other
LTMUTUAL	Other
LTMUTUALFUND	Other
LTMUTUALFUNDISIP	Other
LVGICL	Transport
MAHADISCOM	Bills & Utilities
MAHARASHTRAGRAMINEMI	Other
MAHARASHTRAGRAMINLOAN	Other
MAHARASHTRASTATEEL	Bills & Utilities
MAINTENANCE	Rent & Home
MANHATTANCREDITCARD	Transfers
MAXHEALTH	Health
MAXLIFEINSURANCE	Bills & Utilities
MEBESCOM	Bills & Utilities
MEBSESDELHIBILLDESK	Bills & Utilities
MEDICAL	Health
MEESHO	Shopping
MEIDEACELLULARLIMITED	Bills & Utilities
MEIDEACELLULARLTD	Bills & Utilities
MEMTNLBILLDESK	Bills & Utilities
MERELIANCEINSBILLDESK	Bills & Utilities
MESCOM	Bills & Utilities
METRO	Transport
MEVISABILLPAYBESCOM	Bills & Utilities
MGVCL	Bills & Utilities
MHDIGI	Transport
MINBSESYAMUNA	Bills & Utilities
MINIDEACELLULA	Bills & Utilities
MINMTNLBILLDE	Bills & Utilities
MINMTNLMUMBAI	Bills & Utilities
MINTATASKYCO	Bills & Utilities
MOBILEBILL	Bills & Utilities
MOVIDAIDEA	Bills & Utilities
MOVIDARELIANCEENER	Bills & Utilities
MOVIDATATASKY	Bills & Utilities
MPPKVVCL	Bills & Utilities
MPPKVVCLINDORE	Bills & Utilities
MPPOORVKSHETRA	Bills & Utilities
MPSEB	Bills & Utilities
MSEBBILL	Bills & Utilities
MSEBMAHARASHTRA	Bills & Utilities
MSEDCL	Bills & Utilities
MTNLBILLDESK	Bills & Utilities
MTNLBILLDESKMUMBAI	Bills & Utilities
MTNLBILLDESKMUMBAIIN	Bills & Utilities
MTNLBILLDESKMUMBAIIND	Bills & Utilities
MTNLDELHI	Bills & Utilities
MTNLDELHIBILL	Bills & Utilities
MTNLDOLPHIN	Bills & Utilities
MTNLDOLPHINBIL	Bills & Utilities
MTNLDOLPHINBILLDESK	Bills & Utilities
MTNLDOLPHINDELHIBILL	Bills & Utilities
MTNLGARUDA	Bills & Utilities
MTNLLANDLINEGARUD	Bills & Utilities
MTNLMUM	Bills & Utilities
MTNLMUM10	Bills & Utilities
MTNLMUMBAIBDIN	Bills & Utilities
MTNLMUMBAIBDMTNLMUMBAI	Bills & Utilities
MTNLMUMBAIBDSBIPG	Bills & Utilities
MTNLMUMBAIBILL	Bills & Utilities
MTNLMUMBAILANDLINE	Bills & Utilities
MTNLMUMBAIMUMBAIIN	Bills & Utilities
MTNLMUMBAIMUMBAIIND	Bills & Utilities
MTNLMUMCRM	Bills & Utilities
MTNLNEWDELHI	Bills & Utilities
MTNLNEWDELHIIN	Bills & Utilities
MTNLNEWDELHIIND	Bills & Utilities
MTNLNEWDELHIINDIN	Bills & Utilities
MTNLVISABILL	Bills & Utilities
MTNLVISABILLPAY	Bills & Utilities
MTNLWORLIM	Bills & Utilities
NBPDCL	Bills & Utilities
NETFLIX	Bills & Utilities
NETMEDS	Health
NYKAA	Shopping
OPTICIAN	Health
PARKING	Transport
PASCHIMGUJARATVIJCOLTD	Bills & Utilities
PASTRY	Food & Drink
PATHOLOGY	Health
PAYEEIDEA	Bills & Utilities
PAYEEIDEACELLULAR	Bills & Utilities
PAYEEMSEBA	Bills & Utilities
PAYEEMTNL	Bills & Utilities
PAYEEMTNLMUMBAIDOLPHIN	Bills & Utilities
PESTCONTROL	Rent & Home
PETROL	Transport
PGVCL	Bills & Utilities
PHARMACY	Health
PHARMEASY	Health
PIZZERIA	Food & Drink
PLUMBER	Rent & Home
PNBEMI	Other
PNBLOANEMI	Other
POLICYBAZAAR	Bills & Utilities
POSTOFFICE	Other
POSTPAID	Bills & Utilities
PRACTO	Health
PRAMERICAMUTUALFUND	Other
PRAMERICE	Other
PRIMEVIDEO	Bills & Utilities
PRINCIPALMUTUAL	Other
PRINCIPALMUTUALFUND	Other
PRINTING	Other
PROVISION	Groceries
PSPCL	Bills & Utilities
PURVANCHALLOANEMI	Other
QUANTUMMUTUAL	Other
QUANTUMMUTUALFUND	Other
RAPIDO	Transport
RBLCARD	Transfers
RBLCREDITCARD	Transfers
RBSCREDITCARD	Transfers
RECHARGE	Bills & Utilities
RELENERGYBILLDES	Bills & Utilities
RELENERGYBILLDESK	Bills & Utilities
RELIANCE	Bills & Utilities
RELIANCEBANGALORESURBA	Bills & Utilities
RELIANCEBHAVANIPURAMVI	Bills & Utilities
RELIANCEBHILAIIN	Bills & Utilities
RELIANCEBHUBANE	Bills & Utilities
RELIANCEBROADBAND	Bills & Utilities
RELIANCEC29RDCRAJNGH	Bills & Utilities
RELIANCECAZHAKKALAVI	Bills & Utilities
RELIANCECF	Other
RELIANCECHITHOORIND	Bills & Utilities
RELIANCECOMMB	Bills & Utilities
RELIANCECOMMBI	Bills & Utilities
RELIANCECOMMBILLDESKMU	Bills & Utilities
RELIANCECOMMBILMUMBAI	Bills & Utilities
RELIANCECOMMUN	Bills & Utilities
RELIANCECOMMUNICA	Bills & Utilities
RELIANCEENERGY	Bills & Utilities
RELIANCEENERGYBILL	Bills & Utilities
RELIANCEENERGYLI	Bills & Utilities
RELIANCEENERGYLIMITE	Bills & Utilities
RELIANCEENERGYMUMB	Bills & Utilities
RELIANCEENERGYPAYM	Bills & Utilities
RELIANCEFRESHRA	Bills & Utilities
RELIANCEGANDHIBAZARPA	Bills & Utilities
RELIANCEGE	Bills & Utilities
RELIANCEGSM	Bills & Utilities
RELIANCEGSM13	Bills & Utilities
RELIANCEGURGAONSCO3GU	Bills & Utilities
RELIANCEHOSHANGABADR	Bills & Utilities
RELIANCEINDIRAPURAM	Bills & Utilities
RELIANCEINFOCOM	Bills & Utilities
RELIANCEINFOCOMBIL	Bills & Utilities
RELIANCEINFOCOMMBANGA	Bills & Utilities
RELIANCEINFOCOMMBHUBA	Bills & Utilities
RELIANCEINFOCOMMLIMINA	Bills & Utilities
RELIANCEINFOCOMMNAVI	Bills & Utilities
RELIANCEIRINJALAKUDA	Bills & Utilities
RELIANCEITPARKLTD	Bills & Utilities
RELIANCEKALYANRELIANCE	Bills & Utilities
RELIANCEKOTTAYAM	Bills & Utilities
RELIANCELIFEBILLD	Bills & Utilities
RELIANCELIFEBILLDES	Bills & Utilities
RELIANCELTDABROAD	Bills & Utilities
RELIANCEMADDILAPALEM	Bills & Utilities
RELIANCEMADHAPURHITEHY	Bills & Utilities
RELIANCEMEDIABELGAUMIN	Bills & Utilities
RELIANCEMFBDIN	Bills & Utilities
RELIANCEMMNAGAR	Bills & Utilities
RELIANCEMOBILEBA	Bills & Utilities
RELIANCEMONEYMANAGERFU	Bills & Utilities
RELIANCEMUTUALFUND	Other
RELIANCEMUTUALFUNDISIP	Other
RELIANCENASIRABADROA	Bills & Utilities
RELIANCENAVIMUMBAI2	Bills & Utilities
RELIANCEPEELAM	Bills & Utilities
RELIANCEPIMPLESAUDAGPU	Bills & Utilities
RELIANCERAJKOTIN	Bills & Utilities
RELIANCESALEMRELIANCE	Bills & Utilities
RELIANCESREEHEMADURG	Bills & Utilities
RELIANCESURATIN	Bills & Utilities
RELIANCETHAKURPUKUR	Bills & Utilities
RELIANCETHANERELIANCE	Bills & Utilities
RELIANCEVIJAYAWADA	Bills & Utilities
RELIANCEVIKRAMPURI	Bills & Utilities
RELIANCEWHITEFIELD	Bills & Utilities
RELIGA	Other
RELIGARE	Bills & Utilities
RELIGAREFINVESTLIMITED	Other
RELIHI	Health
RENTPAY	Rent & Home
RESTAURANT	Food & Drink
SALON	Bills & Utilities
SAMATASAHAKARIEMI	Other
SAVINGS	Other
SBBJEMI	Other
SBBJLOANEMI	Other
SBIBANKCREDITCARD	Transfers
SBICREDITCARD	Transfers
SBIEMI	Other
SBILIFE	Bills & Utilities
SBILIFEINSURANCE	Bills & Utilities
SBILOANEMI	Other
SBISIP	Other
SBMEMI	Other
SBPDCL	Bills & Utilities
SBPEMI	Other
SBTEMI	Other
SCHOOL	Other
SCRIPBOX	Other
SHARADLOANEMI	Other
SHRIRAMLIFEINSURANCE	Bills & Utilities
SIKKAB	Bills & Utilities
SIKKABROADBAND	Bills & Utilities
SIKKABROADBANDPVTLTD	Bills & Utilities
SIKKAG	Bills & Utilities
SIMPLELOAN	Other
SMARTPHONE	Shopping
SNACKS	Food & Drink
SOCIETY	Rent & Home
SONYLIV	Bills & Utilities
SOUTHINDIANLOANEMI	Other
SPOTIFY	Bills & Utilities
STANCHARTCARD	Transfers
STANCHARTCREDITCARD	Transfers
STANCHARTEMI	Other
STATEBANKOFPATIALA	Other
STATIONERY	Shopping
SUBSCRIPTION	Bills & Utilities
SUDLIFE	Bills & Utilities
SUPERMARKET	Groceries
TANGEDCO	Bills & Utilities
TATAAIA	Bills & Utilities
TATAAIALIFEINSURANCE	Bills & Utilities
TATAAUTOLOANEMI	Other
TATACAPITAL	Other
TATACARD	Transfers
TATACARDSBI	Transfers
TATACP	Other
TATACREDITCARD	Transfers
TATALOANEMI	Other
TATAMUTUALFUND	Other
TATAPHOTON	Bills & Utilities
TATAPOWER	Bills & Utilities
TATAPOWERBILLDES	Bills & Utilities
TATAPOWERBILLDESK	Bills & Utilities
TATAPOWERCOMPANYLIM	Bills & Utilities
TATAPOWERMUMBAI	Bills & Utilities
TATASKY	Bills & Utilities
TATASKYATOM	Bills & Utilities
TATASKYATOMIVR	Bills & Utilities
TATASKYBILLDESK	Bills & Utilities
TATASKYCOM	Bills & Utilities
TATASKYDT	Bills & Utilities
TATASKYDTH	Bills & Utilities
TATASKYDTHBD	Bills & Utilities
TATASKYDTHBDSBIPGIND	Bills & Utilities
TATASKYDTHBTATASKYDT	Bills & Utilities
TATASKYLTD	Bills & Utilities
TATASKYMU	Bills & Utilities
TATASKYMUMBAIIN	Bills & Utilities
TATASKYTPSL	Bills & Utilities
TATAWALKY	Bills & Utilities
TAXSAVER	Other
TCFSL	Other
TEMPLE	Other
TIKONA	Bills & Utilities
TIKONADIGITALD	Bills & Utilities
TIKONADIGITALDRSBIPG	Bills & Utilities
TIKONADIGITALNETP	Bills & Utilities
TIKONADIGITALNETPVT	Bills & Utilities
TIKONADIGITALNETPVTLT	Bills & Utilities
TIKONADIGITALNETPVTMUM	Bills & Utilities
TIKONADIGITALNETPVTUM	Bills & Utilities
TORRENT	Bills & Utilities
TORRENTPOWER	Bills & Utilities
TORRENTPOWERBHIWAN	Bills & Utilities
TORRENTPOWERLIMITED	Bills & Utilities
TORRENTPOWERLTDSURAT	Bills & Utilities
TRAINFARE	Transport
TRFRTOIDEACELLULAR	Bills & Utilities
TRIDEALPAYTM	Bills & Utilities
TRIDEALPAYTMSBIPHIN	Bills & Utilities
TUITION	Other
UBICREDITCARD	Transfers
UBILOANEMI	Other
UCOBANK	Other
UCOEMI	Other
UDEMY	Other
UGVCL	Bills & Utilities
UHBVN	Bills & Utilities
UNIONCREDITCARD	Transfers
UNIONLOANEMI	Other
UPPCL	Bills & Utilities
UTIMUTUAL	Other
UTIMUTUALFUND	Other
VEGETABLES	Groceries
VETERINARY	Other
VIDEOCOND2H	Bills & Utilities
VIJAYSALES	Shopping
VISABILLPAYAVIVALIFE	Bills & Utilities
VISABILLPAYBESCOM	Bills & Utilities
VISABILLPAYBSESR	Bills & Utilities
VISABILLPAYBSESY	Bills & Utilities
VISABILLPAYCESCMUMBAI	Bills & Utilities
WATERBILL	Bills & Utilities
WBSEDCL	Bills & Utilities
WESCOO	Bills & Utilities
WWWTIKONAINMUMBAIIND	Bills & Utilities
WWWTIKONAINMUMBAIINDIN	Bills & Utilities
XEROX	Other
YESBANKRD	Other
YESEMI	Other
YESRD	Other"""


    val table: Map<String, String> by lazy {
        HashMap<String, String>(2048).apply {
            for (line in BLOB.lineSequence()) {
                if (line.isEmpty()) continue
                val tab = line.indexOf('\t')
                if (tab > 0) put(line.substring(0, tab), line.substring(tab + 1))
            }
        }
    }

    private val SPLIT = Regex("[^A-Za-z0-9]+")

    /**
     * Category for [body], or null when nothing in the table matches.
     *
     * Scans 3-, then 2-, then 1-word windows: the table key holds the words
     * concatenated ("BSESDELHI"), so a multi-word biller only matches on the
     * right window length. Longer windows are tried first so "RELIANCEENERGY"
     * is not pre-empted by a bare "RELIANCE".
     */
    fun lookup(body: String): String? {
        val tokens = SPLIT.split(body.uppercase()).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        val t = table
        for (n in 3 downTo 1) {
            for (i in 0..tokens.size - n) {
                val sb = StringBuilder(n * 8)
                for (j in 0 until n) sb.append(tokens[i + j])
                t[sb.toString()]?.let { return it }
            }
        }
        return null
    }
}
