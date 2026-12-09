import {
  Bookmark,
  Clapperboard,
  Heart,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";
import {
  Button,
  ButtonIcon,
  Card,
  CardContent,
  Tabs,
  TabsContent,
  TabsList,
  TabsTrigger,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Following-Feed.screen.css";

export default function FollowingFeed() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground flex flex-col w-full h-fit min-h-screen h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="px-4 pb-24 grow shrink basis-[0%]">
          <h1 className="font-semibold text-3xl mb-6 pt-12">Following</h1>
          <Tabs defaultValue="following">
            <TabsList className="mb-4 justify-start w-full">
              <TabsTrigger value="for-you">For You</TabsTrigger>
              <TabsTrigger value="following">Following</TabsTrigger>
              <TabsTrigger value="trending">Trending</TabsTrigger>
            </TabsList>
            <TabsContent value="following" className="mt-0">
              <Card className="pt-0 overflow-hidden">
                <div className="relative h-80">
                  <img
                    alt="Cricket batsman"
                    data-authorname="Yogendra Singh"
                    data-authorurl="https://unsplash.com/@yogendras31"
                    data-blurhash="LpLN-;Rj.8xs_4aet7flbcWBIUof"
                    data-photoid="dE3exzmYlKc"
                    src={
                      "https://images.unsplash.com/photo-1593341646782-e0b495cff86d?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHwxfHxjcmlja2V0JTIwYmF0c21hbiUyMGJhdHRpbmclMjBhY3Rpb258ZW58MXwxfHx8MTc5NjY2MDgzMXww&ixlib=rb-4.1.0&q=80&w=1080"
                    }
                    className="size-full object-cover"
                  />
                  <div className="bg-linear-to-t from-black/70 via-black/30 to-transparent text-white absolute inset-x-0 bottom-0 px-4 pt-12 pb-4">
                    <h2 className="font-semibold text-xl">Aarav’s Cricket</h2>
                    <p className="text-sm mt-1">
                      The perfect cover drive, frame by frame
                    </p>
                    <p className="text-white/80 text-xs mt-2">
                      IND v AUS · 0:21
                    </p>
                  </div>
                </div>
                <CardContent className="flex py-3 items-center gap-5">
                  <Button size="sm" variant="ghost" className="px-2 gap-2">
                    <ButtonIcon icon={Heart} className="size-5" />
                    <span>3.2K</span>
                  </Button>
                  <div className="text-muted-foreground text-sm flex items-center gap-2">
                    <MessageCircle className="size-5" />
                    <span>128</span>
                  </div>
                  <Button size="icon-sm" variant="ghost" className="ml-auto">
                    <ButtonIcon icon={Bookmark} className="size-5" />
                  </Button>
                </CardContent>
              </Card>
              <div className="flex mt-4 items-center gap-3">
                <img
                  alt="Group of people playing cricket on a field"
                  data-authorname="Craig Hughes"
                  data-authorurl="https://unsplash.com/@myb777_photography"
                  data-blurhash="LfDADQV@M|of-@WBWAof%Na#V@oM"
                  data-photoid="ReRVzRPFJzA"
                  src={
                    "https://images.unsplash.com/photo-1552435053-01c010307582?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHw1fHxjcmlja2V0JTIwbWF0Y2glMjBiYXRzbWFuJTIwcGxheWluZyUyMG9uJTIwZmllbGR8ZW58MXwwfHx8MTc5NjY2MDgzMXww&ixlib=rb-4.1.0&q=80&w=1080"
                  }
                  className="rounded-md shrink-0 size-16 object-cover"
                />
                <div className="grow shrink min-w-0 basis-[0%]">
                  <p className="font-medium text-sm">
                    Spin Lab · Reading Zampa’s googly
                  </p>
                  <p className="text-muted-foreground text-xs mt-1">0:34</p>
                </div>
              </div>
            </TabsContent>
          </Tabs>
        </main>
        <nav
          aria-label="Main navigation"
          className="backdrop-blur-sm bg-background/80 border-x-border border-t border-t-border border-b-border flex fixed z-50 inset-x-0 bottom-0 pb-2"
        >
          <button
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <House className="size-5" />
            <span className="text-xs">Home</span>
          </button>
          <button
            aria-current="page"
            type="button"
            className="text-primary flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <Clapperboard className="size-5" />
            <span className="text-xs">Reels</span>
          </button>
          <button
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <MessageCircle className="size-5" />
            <span className="text-xs">AI Chat</span>
          </button>
          <button
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <SquarePlay className="size-5" />
            <span className="text-xs">Streaming</span>
          </button>
        </nav>
      </div>
    </div>
  );
}
